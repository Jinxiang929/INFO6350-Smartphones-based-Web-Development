import re
from time import time

from flask import Blueprint, g, jsonify, request

from auth import require_access_token, user_database
from sms_agent import AGENT_REQUEST_PREFIX, LINE_A, LINE_B, enqueue_agent_reply

sms_gateway = Blueprint("sms_gateway", __name__, url_prefix="/api/sms")
SANDBOX_LINES = {LINE_A, LINE_B}
BOOKING_CONFIRMATION_PREFIX = "booking-confirmation:"
PAYMENT_CONFIRMATION_PREFIX = "payment-confirmation:"


def ensure_messages_table(db):
    db.execute("""
        CREATE TABLE IF NOT EXISTS sandbox_sms (
            id INTEGER PRIMARY KEY,
            owner_email TEXT NOT NULL,
            request_id TEXT NOT NULL,
            from_number TEXT NOT NULL,
            to_number TEXT NOT NULL,
            body TEXT NOT NULL,
            sent_at INTEGER NOT NULL,
            UNIQUE (owner_email, request_id)
        )
    """)
    db.execute("""
        CREATE INDEX IF NOT EXISTS sandbox_sms_owner_id
        ON sandbox_sms (owner_email, id)
    """)


def insert_sandbox_message(db, owner_email, request_id, sender, recipient, body):
    ensure_messages_table(db)
    return db.execute(
        """
        INSERT INTO sandbox_sms
            (owner_email, request_id, from_number, to_number, body, sent_at)
        VALUES (?, ?, ?, ?, ?, ?)
        ON CONFLICT(owner_email, request_id) DO NOTHING
        """,
        (owner_email, request_id, sender, recipient, body, int(time())),
    ).rowcount


def message_json(row):
    message_id, sender, recipient, body, sent_at, request_id = row
    return {
        "id": message_id,
        "from_number": sender,
        "to_number": recipient,
        "body": body,
        "sent_at": sent_at,
        "is_automated": request_id.startswith(AGENT_REQUEST_PREFIX),
    }


@sms_gateway.get("/messages")
@require_access_token
def list_messages():
    with user_database() as db:
        ensure_messages_table(db)
        rows = db.execute(
            """
            SELECT id, from_number, to_number, body, sent_at, request_id
            FROM sandbox_sms
            WHERE owner_email = ?
            ORDER BY id DESC
            LIMIT 100
            """,
            (g.account_email,),
        ).fetchall()

    return jsonify([message_json(row) for row in reversed(rows)])


@sms_gateway.post("/messages")
@require_access_token
def send_message():
    payload = request.get_json(silent=True)
    if not isinstance(payload, dict):
        return jsonify(error="Send a JSON object."), 400

    sender = payload.get("from_number")
    recipient = payload.get("to_number")
    request_id = payload.get("request_id")
    body = payload.get("body")

    if (
        not isinstance(sender, str)
        or not isinstance(recipient, str)
        or {sender, recipient} != SANDBOX_LINES
    ):
        return jsonify(error="Choose two different sandbox numbers."), 400
    if not isinstance(request_id, str) or not re.fullmatch(
        r"[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}", request_id
    ):
        return jsonify(error="A valid request ID is required."), 400
    if not isinstance(body, str) or not 1 <= len(body.strip()) <= 480:
        return jsonify(error="Enter a message from 1 to 480 characters."), 400

    body = body.strip()
    with user_database() as db:
        inserted = insert_sandbox_message(db, g.account_email, request_id, sender, recipient, body)
        row = db.execute(
            """
            SELECT id, from_number, to_number, body, sent_at, request_id
            FROM sandbox_sms
            WHERE owner_email = ? AND request_id = ?
            """,
            (g.account_email, request_id),
        ).fetchone()
        
        if inserted:
            enqueue_agent_reply(db, row[0], sender, recipient)

    if row[1:4] != (sender, recipient, body):
        return jsonify(error="This request ID belongs to a different message."), 409

    return jsonify(message_json(row)), 201 if inserted else 200