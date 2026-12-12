from dataclasses import dataclass
from datetime import datetime, timezone
from decimal import Decimal
from os import getenv
from uuid import uuid4

import stripe
from flask import Blueprint, abort, current_app, g, jsonify, request
from google.auth.exceptions import GoogleAuthError
from requests.exceptions import RequestException

from auth import require_access_token, user_database
from booking import SERVICES, ensure_booking_table, sync_canceled_booking, write_booking_ranges
from store_catalog import CATALOG, STORE_ZONE
from booking_qr import booking_qr_response
from sms_agent import LINE_A, LINE_B
from sms_gateway import PAYMENT_CONFIRMATION_PREFIX, insert_sandbox_message

payments = Blueprint("booking_payments", __name__)
AMOUNT = 1000
CURRENCY = "usd"


def stripe_client():
    key = getenv("STRIPE_SECRET_KEY", "").strip()
    if not key.startswith("sk_test_"):
        current_app.logger.warning("A Stripe Sandbox secret key is required.")
        abort(503)
    return stripe.StripeClient(key, http_client=stripe.RequestsClient(timeout=6))


def stripe_sessions():
    return stripe_client().v1.checkout.sessions


def require_owned_booking(booking_id):
    with user_database() as db:
        ensure_booking_table(db)
        row = db.execute(
            """
            SELECT canceled_at FROM sandbox_bookings
            WHERE id = ? AND owner_email = ? AND sheet_written = 1
            """,
            (booking_id, g.account_email),
        ).fetchone()
    if row is None:
        abort(404)
    return row[0]


def ensure_payment_table(db):
    db.execute("""
        CREATE TABLE IF NOT EXISTS sandbox_booking_payments (
            booking_id INTEGER PRIMARY KEY,
            attempt_key TEXT NOT NULL,
            session_id TEXT UNIQUE,
            payment_intent TEXT,
            sheet_written INTEGER NOT NULL DEFAULT 0
        )
    """)


def payment_row(booking_id):
    with user_database() as db:
        ensure_payment_table(db)
        db.execute(
            """
            INSERT INTO sandbox_booking_payments (booking_id, attempt_key)
            VALUES (?, ?)
            ON CONFLICT(booking_id) DO NOTHING
            """,
            (booking_id, uuid4().hex),
        )
        return db.execute(
            """
            SELECT attempt_key, session_id, payment_intent, sheet_written
            FROM sandbox_booking_payments WHERE booking_id = ?
            """,
            (booking_id,),
        ).fetchone()


def record_paid_session(session):
    reference = session.get("client_reference_id") or ""
    intent = session.get("payment_intent")
    if not (
        reference.isascii() and reference.isdigit() and len(reference) <= 18
        and isinstance(intent, str) and intent.startswith("pi_")
        and session.get("livemode") is False
        and session.get("mode") == "payment"
        and session.get("status") == "complete"
        and session.get("payment_status") == "paid"
        and session.get("amount_total") == AMOUNT
        and session.get("currency") == CURRENCY
    ):
        return None

    booking_id = int(reference)
    with user_database() as db:
        ensure_payment_table(db)
        matched = db.execute(
            """
            UPDATE sandbox_booking_payments
            SET payment_intent = ?
            WHERE booking_id = ? AND session_id = ?
                AND (payment_intent IS NULL OR payment_intent = ?)
            """,
            (intent, booking_id, session["id"], intent),
        ).rowcount
    return booking_id if matched == 1 else None


def sync_paid_booking(booking_id, intent):
    with user_database() as db:
        ensure_booking_table(db)
        row = db.execute(
            """
            SELECT store_id, service_id, booking_date, booking_time, created_at, owner_email
            FROM sandbox_bookings WHERE id = ?
            """,
            (booking_id,),
        ).fetchone()
    if row is None:
        raise ValueError("The booking is missing.")

    store_id, service, date, time, created_at, email = row
    sheet_row = booking_id + 1
    write_booking_ranges([
        {"range": f"Bookings!A{sheet_row}:I{sheet_row}", "values": [[
            booking_id, CATALOG[store_id].name, SERVICES[service], date, time,
            STORE_ZONE, "confirmed", created_at, email,
        ]]},
        {"range": f"Bookings!K{sheet_row}", "values": [[intent]]},
    ])


def send_payment_confirmation_sms(booking_id):
    amount = Decimal(AMOUNT).scaleb(-2)
    body = (
        f"OneConnect: Payment received for booking #{booking_id}. "
        f"Amount paid: {CURRENCY.upper()} {amount:.2f}."
    )
    with user_database() as db:
        row = db.execute(
            "SELECT owner_email FROM sandbox_bookings WHERE id = ?",
            (booking_id,),
        ).fetchone()
        if row is not None:
            insert_sandbox_message(
                db, row[0], f"{PAYMENT_CONFIRMATION_PREFIX}{booking_id}", LINE_B, LINE_A, body
            )


def payment_state(booking_id):
    _, _, intent, sheet_written = payment_row(booking_id)
    if not intent:
        return {"status": "unpaid", "sheet_synced": True}

    send_payment_confirmation_sms(booking_id)
    paid = {"status": "paid", "amount_minor": AMOUNT, "currency": CURRENCY}
    if sheet_written:
        return {**paid, "sheet_synced": True}

    try:
        sync_paid_booking(booking_id, intent)
    except (GoogleAuthError, RequestException, OSError, KeyError, ValueError) as error:
        current_app.logger.warning("Payment %s Sheets write failed: %s", booking_id, type(error).__name__)
        return {**paid, "sheet_synced": False}

    with user_database() as db:
        db.execute(
            "UPDATE sandbox_booking_payments SET sheet_written = 1 WHERE booking_id = ?",
            (booking_id,),
        )
    return {**paid, "sheet_synced": True}


@payments.errorhandler(stripe.StripeError)
def stripe_error(error):
    current_app.logger.warning("Stripe request failed: %s", type(error).__name__)
    return jsonify(error="Stripe is temporarily unavailable. Please retry."), 503


def ensure_sheet_intents_table(db):
    db.execute("""
        CREATE TABLE IF NOT EXISTS sandbox_booking_sheet_intents (
            booking_id INTEGER PRIMARY KEY,
            intent_id TEXT NOT NULL UNIQUE
        )
    """)


def get_sheet_intent_id(booking_id):
    with user_database() as db:
        ensure_sheet_intents_table(db)
        row = db.execute(
            "SELECT intent_id FROM sandbox_booking_sheet_intents WHERE booking_id = ?",
            (booking_id,),
        ).fetchone()
    return row[0] if row else None


def record_paid_intent(intent):
    if not (
        intent.get("livemode") is False
        and intent.get("status") == "succeeded"
        and intent.get("amount_received") == AMOUNT
        and intent.get("currency") == CURRENCY
    ):
        return None

    with user_database() as db:
        ensure_sheet_intents_table(db)
        row = db.execute(
            "SELECT booking_id FROM sandbox_booking_sheet_intents WHERE intent_id = ?",
            (intent["id"],),
        ).fetchone()
        if row is None:
            return None
        booking_id = row[0]
        updated = db.execute(
            """
            UPDATE sandbox_booking_payments SET payment_intent = ?
            WHERE booking_id = ? AND (payment_intent IS NULL OR payment_intent = ?)
            """,
            (intent["id"], booking_id, intent["id"]),
        ).rowcount
    return booking_id if updated == 1 else None


def expire_checkout_if_open(session_id, sessions):
    session = sessions.retrieve(session_id).to_dict()
    if session["status"] == "open":
        try:
            session = sessions.expire(session_id).to_dict()
        except stripe.InvalidRequestError:
            session = sessions.retrieve(session_id).to_dict()
    return session


def resolve_old_checkout(booking_id, session_id, sessions):
    session = expire_checkout_if_open(session_id, sessions)
    if record_paid_session(session) == booking_id:
        return "paid"
    if session["status"] != "expired" or session.get("payment_status") != "unpaid":
        return "processing"

    with user_database() as db:
        db.execute(
            "UPDATE sandbox_booking_payments SET session_id = NULL WHERE booking_id = ? AND session_id = ?",
            (booking_id, session_id),
        )
    return "expired"


def reset_canceled_intent(booking_id, intent_id):
    with user_database() as db:
        removed = db.execute(
            "DELETE FROM sandbox_booking_sheet_intents WHERE booking_id = ? AND intent_id = ?",
            (booking_id, intent_id),
        ).rowcount
        if removed:
            db.execute(
                "UPDATE sandbox_booking_payments SET attempt_key = ? WHERE booking_id = ?",
                (uuid4().hex, booking_id),
            )


@payments.post("/api/bookings/<int:booking_id>/payment-intent")
@require_access_token
def open_payment_sheet(booking_id):
    if require_owned_booking(booking_id) is not None:
        return jsonify(error="This appointment is canceled."), 409
    attempt, session_id, paid, _ = payment_row(booking_id)
    if paid:
        return jsonify(payment_state(booking_id))

    client = stripe_client()
    if session_id:
        status = resolve_old_checkout(booking_id, session_id, client.v1.checkout.sessions)
        if status == "paid":
            return jsonify(payment_state(booking_id))
        if status == "processing":
            return jsonify(status="processing", sheet_synced=True)

    intents = client.v1.payment_intents
    intent_id = get_sheet_intent_id(booking_id)
    if intent_id:
        intent = intents.retrieve(intent_id).to_dict()
        if intent["status"] == "canceled":
            reset_canceled_intent(booking_id, intent_id)
            return jsonify(error="The payment expired. Tap Pay with Stripe again."), 409
    else:
        intent = intents.create(
            {
                "amount": AMOUNT,
                "currency": CURRENCY,
                "metadata": {"booking_id": str(booking_id), "payment_source": "oneconnect_sheet"},
            },
            options={"idempotency_key": f"oneconnect-sheet-v2-{attempt}"},
        ).to_dict()
        with user_database() as db:
            ensure_sheet_intents_table(db)
            db.execute(
                """
                INSERT INTO sandbox_booking_sheet_intents (booking_id, intent_id)
                SELECT p.booking_id, ?
                FROM sandbox_booking_payments AS p
                JOIN sandbox_bookings AS b ON b.id = p.booking_id
                WHERE p.booking_id = ? AND p.attempt_key = ?
                    AND p.session_id IS NULL AND p.payment_intent IS NULL AND b.canceled_at IS NULL
                ON CONFLICT(booking_id) DO NOTHING
                """,
                (intent["id"], booking_id, attempt),
            )
        if get_sheet_intent_id(booking_id) != intent["id"]:
            return jsonify(error="Refresh payment before trying again."), 409

    if record_paid_intent(intent) == booking_id:
        return jsonify(payment_state(booking_id))
    if intent["status"] == "processing":
        return jsonify(status="processing", sheet_synced=True)
    if require_owned_booking(booking_id) is not None:
        return jsonify(error="This appointment is canceled."), 409
    response = jsonify(status="unpaid", sheet_synced=True, client_secret=intent["client_secret"])
    response.headers["Cache-Control"] = "no-store"
    return response


@payments.post("/api/bookings/<int:booking_id>/payment-status")
@require_access_token
def refresh_payment(booking_id):
    if require_owned_booking(booking_id) is not None:
        return jsonify(status="canceled", sheet_synced=True)
    _, session_id, paid, _ = payment_row(booking_id)
    if paid:
        return jsonify(payment_state(booking_id))

    intent_id = get_sheet_intent_id(booking_id)
    if intent_id:
        intent = stripe_client().v1.payment_intents.retrieve(intent_id).to_dict()
        record_paid_intent(intent)
        if intent["status"] == "processing":
            return jsonify(status="processing", sheet_synced=True)
    elif session_id:
        session = stripe_sessions().retrieve(session_id).to_dict()
        record_paid_session(session)
    return jsonify(payment_state(booking_id))


@dataclass(frozen=True)
class CancellationSnapshot:
    canceled_at: str | None
    payment_intent: str | None
    session_id: str | None
    intent_id: str | None


def cancellation_snapshot(db, booking_id):
    row = db.execute(
        """
        SELECT b.canceled_at, p.payment_intent, p.session_id, s.intent_id
        FROM sandbox_bookings AS b
        LEFT JOIN sandbox_booking_payments AS p ON p.booking_id = b.id
        LEFT JOIN sandbox_booking_sheet_intents AS s ON s.booking_id = b.id
        WHERE b.id = ? AND b.owner_email = ? AND b.sheet_written = 1
        """,
        (booking_id, g.account_email),
    ).fetchone()
    return CancellationSnapshot(*row) if row else None


def stop_unpaid_checkout(booking_id, snapshot):
    if not snapshot.session_id and not snapshot.intent_id:
        return True

    client = stripe_client()
    if snapshot.session_id:
        session = expire_checkout_if_open(snapshot.session_id, client.v1.checkout.sessions)
        if record_paid_session(session) == booking_id:
            payment_state(booking_id)
            return False
        if session["status"] != "expired" or session.get("payment_status") != "unpaid":
            return False

    if snapshot.intent_id:
        intents = client.v1.payment_intents
        intent = intents.retrieve(snapshot.intent_id).to_dict()
        if intent["status"] in {"requires_payment_method", "requires_confirmation", "requires_action"}:
            try:
                intent = intents.cancel(snapshot.intent_id).to_dict()
            except stripe.InvalidRequestError:
                intent = intents.retrieve(snapshot.intent_id).to_dict()

        if record_paid_intent(intent) == booking_id:
            payment_state(booking_id)
            return False
        if intent["status"] != "canceled" or intent.get("amount_received", 0) != 0:
            return False

    return True


def cancellation_response(booking_id):
    with user_database() as db:
        synced = db.execute(
            "SELECT cancellation_sheet_written FROM sandbox_bookings WHERE id = ?",
            (booking_id,),
        ).fetchone()
    if synced and synced[0]:
        return jsonify(status="canceled", cancellation_sheet_synced=True)

    try:
        sync_canceled_booking(booking_id)
    except (GoogleAuthError, RequestException, OSError, KeyError, ValueError) as error:
        current_app.logger.warning("Cancellation %s Sheets write failed: %s", booking_id, type(error).__name__)
        return jsonify(status="canceled", cancellation_sheet_synced=False), 202
    return jsonify(status="canceled", cancellation_sheet_synced=True)


@payments.post("/api/bookings/<int:booking_id>/cancel")
@require_access_token
def cancel_appointment(booking_id):
    with user_database() as db:
        ensure_booking_table(db)
        ensure_payment_table(db)
        ensure_sheet_intents_table(db)
        original = cancellation_snapshot(db, booking_id)

    if original is None:
        abort(404)
    if original.canceled_at is not None:
        return cancellation_response(booking_id)
    if original.payment_intent or not stop_unpaid_checkout(booking_id, original):
        return jsonify(error="This appointment is paid or its payment is still processing."), 409

    with user_database() as db:
        db.execute("BEGIN IMMEDIATE")
        current = cancellation_snapshot(db, booking_id)
        if current is None:
            abort(404)
        if current.canceled_at is None:
            if current != original:
                return jsonify(error="Payment status changed. Refresh before trying again."), 409
            db.execute(
                """
                UPDATE sandbox_bookings
                SET canceled_at = ?, cancellation_sheet_written = 0
                WHERE id = ?
                """,
                (datetime.now(timezone.utc).isoformat(), booking_id),
            )

    return cancellation_response(booking_id)


@payments.get("/api/bookings")
@require_access_token
def list_my_appointments():
    with user_database() as db:
        ensure_booking_table(db)
        ensure_payment_table(db)
        rows = db.execute(
            """
            SELECT b.id, b.store_id, b.service_id, b.booking_date, b.booking_time,
                   p.payment_intent IS NOT NULL AS paid, b.canceled_at, b.cancellation_sheet_written
            FROM sandbox_bookings AS b
            LEFT JOIN sandbox_booking_payments AS p ON p.booking_id = b.id
            WHERE b.owner_email = ? AND b.sheet_written = 1
            ORDER BY b.booking_date DESC, b.booking_time DESC, b.id DESC
            """,
            (g.account_email,),
        ).fetchall()

    appointments = []
    for booking_id, store_id, service_id, date, time, paid, canceled_at, cancellation_synced in rows:
        store = CATALOG.get(store_id)
        appointments.append({
            "booking_id": booking_id,
            "store": store.name if store else store_id,
            "service": SERVICES.get(service_id, service_id),
            "date": date,
            "time": time,
            "time_zone": STORE_ZONE,
            "payment_status": "paid" if paid else "unpaid",
            "status": "canceled" if canceled_at else "confirmed",
            "cancellation_sheet_synced": not canceled_at or bool(cancellation_synced),
        })
    return jsonify(appointments)


@payments.get("/api/bookings/<int:booking_id>/qr")
@require_access_token
def booking_details_qr(booking_id):
    if require_owned_booking(booking_id) is not None:
        return jsonify(error="This appointment is canceled."), 409
    with user_database() as db:
        ensure_payment_table(db)
        paid = db.execute(
            """
            SELECT 1 FROM sandbox_booking_payments
            WHERE booking_id = ? AND payment_intent IS NOT NULL
            """,
            (booking_id,),
        ).fetchone()

    if paid is None:
        return jsonify(error="Complete the payment before requesting the QR code."), 409

    return booking_qr_response(booking_id)

@payments.post("/stripe/webhook")
def stripe_webhook():
    secret = getenv("STRIPE_WEBHOOK_SECRET", "").strip()
    if not secret:
        abort(503)
    try:
        event = stripe.Webhook.construct_event(
            request.get_data(), request.headers.get("Stripe-Signature", ""), secret
        )
    except (ValueError, stripe.SignatureVerificationError):
        return "", 400

    booking_id = None
    if event.type == "payment_intent.succeeded":
        booking_id = record_paid_intent(event.data.object.to_dict())
    elif event.type == "checkout.session.completed":
        booking_id = record_paid_session(event.data.object.to_dict())
    if booking_id is not None and not payment_state(booking_id)["sheet_synced"]:
        return "", 503
    return "", 204


@payments.get("/checkout/return")
def checkout_return():
    return "<h1>Checkout closed</h1><p>Return to OneConnect and refresh the payment status.</p>"
