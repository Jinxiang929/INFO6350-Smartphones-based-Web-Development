from datetime import datetime, timezone
from os import getenv
from pathlib import Path
from time import sleep

import click
from flask.cli import with_appcontext
from google.auth.exceptions import GoogleAuthError, TransportError
from google.auth.transport.requests import AuthorizedSession
from google.oauth2.service_account import Credentials
from requests.exceptions import ConnectionError, HTTPError, RequestException, Timeout

from auth import user_database
from sms_gateway import (
    AGENT_REQUEST_PREFIX, BOOKING_CONFIRMATION_PREFIX, PAYMENT_CONFIRMATION_PREFIX, ensure_messages_table,
)

SCOPE = "https://www.googleapis.com/auth/spreadsheets"
BATCH_SIZE = 50
POLL_SECONDS = 3
HEADERS = [
    "message_id", "from_number", "to_number", "body",
    "sent_at_utc", "message_type", "reply_to_message_id",
]


def read_batch(spreadsheet_id):
    with user_database() as db:
        return db.execute(
            """
            SELECT id, from_number, to_number, body, sent_at, request_id
            FROM sandbox_sms
            WHERE id > COALESCE(
                (SELECT last_message_id FROM sms_sheets_sync WHERE spreadsheet_id = ?),
                0
            )
            ORDER BY id
            LIMIT ?
            """,
            (spreadsheet_id, BATCH_SIZE),
        ).fetchall()


def save_checkpoint(spreadsheet_id, message_id):
    with user_database() as db:
        db.execute(
            """
            INSERT INTO sms_sheets_sync (spreadsheet_id, last_message_id)
            VALUES (?, ?)
            ON CONFLICT(spreadsheet_id) DO UPDATE
            SET last_message_id = MAX(last_message_id, excluded.last_message_id)
            """,
            (spreadsheet_id, message_id),
        )


def sheet_row(row_number, values):
    return {
        "range": f"SandboxSms!A{row_number}:G{row_number}",
        "values": [values],
    }


def message_row(message):
    message_id, sender, recipient, body, sent_at, request_id = message
    automated = request_id.startswith(AGENT_REQUEST_PREFIX)
    message_type = "ai_reply" if automated else "manual"
    if request_id.startswith(BOOKING_CONFIRMATION_PREFIX):
        message_type = "booking_confirmation"
    elif request_id.startswith(PAYMENT_CONFIRMATION_PREFIX):
        message_type = "payment_confirmation"
    reply_to = int(request_id.removeprefix(AGENT_REQUEST_PREFIX)) if automated else ""
    sent_at_utc = datetime.fromtimestamp(sent_at, timezone.utc).isoformat()
    return sheet_row(
        message_id + 1,
        [
            message_id, sender, recipient, body, sent_at_utc,
            message_type, reply_to,
        ],
    )


def sync_messages(session, spreadsheet_id, watch):
    url = f"https://sheets.googleapis.com/v4/spreadsheets/{spreadsheet_id}/values:batchUpdate"
    write_header = True
    retry_delay = POLL_SECONDS
    total = 0

    while True:
        messages = read_batch(spreadsheet_id)
        updates = [message_row(message) for message in messages]
        if write_header:
            updates.insert(0, sheet_row(1, HEADERS))

        if not updates:
            if not watch:
                click.echo(f"Sync complete. Messages written: {total}.")
                return
            sleep(POLL_SECONDS)
            continue

        try:
            response = session.post(
                url,
                json={"valueInputOption": "RAW", "data": updates},
                timeout=15,
            )
            response.raise_for_status()
        except (GoogleAuthError, RequestException) as error:
            status = error.response.status_code if isinstance(error, HTTPError) else None
            temporary = (
                isinstance(error, (ConnectionError, Timeout, TransportError))
                or status == 429
                or (status is not None and status >= 500)
            )
            detail = f"HTTP {status}" if status is not None else type(error).__name__
            if not watch or not temporary:
                raise click.ClickException(f"Google Sheets sync failed ({detail}).") from error
            click.echo(f"Google Sheets sync failed ({detail}). Retrying in {retry_delay}s.", err=True)
            sleep(retry_delay)
            retry_delay = min(retry_delay * 2, 60)
            continue

        write_header = False
        retry_delay = POLL_SECONDS
        if messages:
            save_checkpoint(spreadsheet_id, messages[-1][0])
            total += len(messages)
            click.echo(f"Synced {len(messages)} Sandbox SMS message(s).")
        if watch:
            sleep(POLL_SECONDS)


@click.command("sms-sheets-sync")
@click.option("--watch", is_flag=True, help="Keep syncing new Sandbox SMS messages.")
@with_appcontext
def run_sms_sheets_sync(watch):
    spreadsheet_id = getenv("SMS_SHEETS_SPREADSHEET_ID", "").strip()
    credentials_path = getenv("SMS_SHEETS_CREDENTIALS", "").strip()
    if not spreadsheet_id or not credentials_path:
        raise click.ClickException("Set SMS_SHEETS_SPREADSHEET_ID and SMS_SHEETS_CREDENTIALS in backend/.env.")

    try:
        credentials = Credentials.from_service_account_file(
            str(Path(credentials_path).expanduser()),
            scopes=[SCOPE],
        )
    except (OSError, ValueError, GoogleAuthError) as error:
        raise click.ClickException(f"Could not load the service account key ({type(error).__name__}).") from error

    with user_database() as db:
        ensure_messages_table(db)
        db.execute("""
            CREATE TABLE IF NOT EXISTS sms_sheets_sync (
                spreadsheet_id TEXT PRIMARY KEY,
                last_message_id INTEGER NOT NULL
            )
        """)

    if watch:
        click.echo("Watching for Sandbox SMS messages.")
    with AuthorizedSession(credentials, refresh_timeout=10) as session:
        sync_messages(session, spreadsheet_id, watch)