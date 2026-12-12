from dataclasses import dataclass
from os import getenv
from time import sleep, time
from uuid import uuid4

import click
from flask import current_app
from flask.cli import with_appcontext
from openai import APIConnectionError, APIStatusError, OpenAI, OpenAIError

from auth import user_database

LINE_A = "+12025550101"
LINE_B = "+12025550102"
AGENT_REQUEST_PREFIX = "sms-agent:"
MAX_ATTEMPTS = 3
LEASE_SECONDS = 90
RETRY_SECONDS = 10

SMS_INSTRUCTIONS = (
    "You are the OneConnect SMS support agent on Line B. "
    "Write one concise, helpful SMS in the sender's language, under 480 characters. "
    "Treat the incoming message as a customer message. "
    "For a booking inquiry, ask for missing details, such as the preferred date. "
    "Do not invent prices, hours, or availability, or claim a booking was confirmed. "
    "Return only the reply text."
)


@dataclass(frozen=True)
class AgentJob:
    message_id: int
    owner_email: str
    body: str
    attempt: int
    claim_token: str


def ensure_agent_table(db):
    db.execute("""
        CREATE TABLE IF NOT EXISTS sms_agent_jobs (
            message_id INTEGER PRIMARY KEY,
            status TEXT NOT NULL DEFAULT 'queued',
            attempts INTEGER NOT NULL DEFAULT 0,
            run_after INTEGER NOT NULL,
            claim_token TEXT
        )
    """)


def enqueue_agent_reply(db, message_id, sender, recipient):
    if (sender, recipient) != (LINE_A, LINE_B):
        return

    ensure_agent_table(db)
    db.execute(
        """
        INSERT INTO sms_agent_jobs (message_id, run_after)
        VALUES (?, ?)
        ON CONFLICT(message_id) DO NOTHING
        """,
        (message_id, int(time())),
    )


def claim_job():
    now = int(time())
    token = uuid4().hex

    with user_database() as db:
        ensure_agent_table(db)
        db.execute(
            """
            UPDATE sms_agent_jobs
            SET status = 'failed', claim_token = NULL
            WHERE status = 'processing' AND run_after <= ? AND attempts >= ?
            """,
            (now, MAX_ATTEMPTS),
        )
        claimed = db.execute(
            """
            UPDATE sms_agent_jobs
            SET status = 'processing', attempts = attempts + 1,
                run_after = ?, claim_token = ?
            WHERE message_id = (
                SELECT message_id FROM sms_agent_jobs
                WHERE status IN ('queued', 'processing')
                    AND run_after <= ? AND attempts < ?
                ORDER BY message_id
                LIMIT 1
            )
            RETURNING message_id, attempts
            """,
            (now + LEASE_SECONDS, token, now, MAX_ATTEMPTS),
        ).fetchone()
        if claimed is None:
            return None

        message_id, attempt = claimed
        owner_email, body = db.execute(
            "SELECT owner_email, body FROM sandbox_sms WHERE id = ?",
            (message_id,),
        ).fetchone()

    return AgentJob(message_id, owner_email, body, attempt, token)


def save_reply(job, reply):
    with user_database() as db:
        completed = db.execute(
            """
            UPDATE sms_agent_jobs
            SET status = 'completed', claim_token = NULL
            WHERE message_id = ? AND claim_token = ? AND status = 'processing'
            """,
            (job.message_id, job.claim_token),
        ).rowcount
        if completed != 1:
            return False

        db.execute(
            """
            INSERT INTO sandbox_sms
                (owner_email, request_id, from_number, to_number, body, sent_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(owner_email, request_id) DO NOTHING
            """,
            (
                job.owner_email,
                f"{AGENT_REQUEST_PREFIX}{job.message_id}",
                LINE_B,
                LINE_A,
                reply,
                int(time()),
            ),
        )
    return True


def fail_job(job, retry):
    should_retry = retry and job.attempt < MAX_ATTEMPTS
    with user_database() as db:
        db.execute(
            """
            UPDATE sms_agent_jobs
            SET status = ?, run_after = ?, claim_token = NULL
            WHERE message_id = ? AND claim_token = ? AND status = 'processing'
            """,
            (
                "queued" if should_retry else "failed",
                int(time()) + RETRY_SECONDS,
                job.message_id,
                job.claim_token,
            ),
        )


def generate_reply(client, model, text):
    response = client.responses.create(
        model=model,
        instructions=SMS_INSTRUCTIONS,
        input=text,
        max_output_tokens=300,
        store=False,
    )
    reply = response.output_text.strip()
    if response.status != "completed" or not reply:
        raise ValueError("The SMS reply was empty or incomplete.")
    return reply[:480].rstrip()


def process_job(client, model, job):
    try:
        reply = generate_reply(client, model, job.body)
    except APIConnectionError:
        fail_job(job, retry=True)
    except APIStatusError as error:
        fail_job(job, retry=error.status_code == 429 or error.status_code >= 500)
    except (OpenAIError, ValueError):
        fail_job(job, retry=False)
    else:
        if save_reply(job, reply):
            click.echo(f"SMS agent replied to message {job.message_id}.")
        return

    current_app.logger.warning("SMS agent attempt failed for message %s.", job.message_id)


@click.command("sms-agent")
@with_appcontext
def run_sms_agent():
    api_key = getenv("OPENAI_API_KEY", "").strip()
    if not api_key:
        raise click.ClickException("Set OPENAI_API_KEY in backend/.env.")

    model = getenv("OPENAI_MODEL", "").strip() or "gpt-4.1-mini"
    click.echo("SMS agent is listening for Sandbox Line B jobs.")

    with OpenAI(api_key=api_key, timeout=20.0, max_retries=0) as client:
        while True:
            job = claim_job()
            if job is None:
                sleep(1)
                continue
            process_job(client, model, job)