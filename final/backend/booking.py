from datetime import datetime, timedelta, timezone
from os import environ
from pathlib import Path
from zoneinfo import ZoneInfo

import click
from flask.cli import with_appcontext
from flask import Blueprint, current_app, g, jsonify, request
from google.auth.exceptions import GoogleAuthError
from google.auth.transport.requests import AuthorizedSession
from google.oauth2.service_account import Credentials
from requests.exceptions import RequestException

from auth import require_access_token, user_database
from sms_agent import LINE_A, LINE_B
from sms_gateway import BOOKING_CONFIRMATION_PREFIX, insert_sandbox_message
from sms_sheets import SCOPE
from store_catalog import CATALOG, DEFAULT_STORE_ID, STORE_ZONE, find_store

booking = Blueprint("booking", __name__, url_prefix="/api/bookings")
SERVICES = {"consultation": "Consultation", "fitting": "Fitting Appointment"}
TIMES = ("10:00", "11:00", "14:00", "15:00")
HEADERS = [
    "booking_id", "store", "service", "date", "time",
    "time_zone", "status", "created_at_utc", "customer_email",
]


def booking_dates():
    today = datetime.now(ZoneInfo(STORE_ZONE)).date()
    return [(today + timedelta(days=offset)).isoformat() for offset in range(1, 8)]


@booking.get("/options")
@require_access_token
def booking_options():
    store = find_store(request.args.get("store_id", DEFAULT_STORE_ID))
    if store is None:
        return jsonify(error="Store not found."), 404
    return jsonify(
        store_id=store.id,
        store=store.name,
        time_zone=STORE_ZONE,
        services=[{"id": key, "name": name} for key, name in SERVICES.items()],
        dates=booking_dates(),
        times=TIMES,
    )


BOOKINGS_TABLE = """
    CREATE TABLE IF NOT EXISTS sandbox_bookings (
        id INTEGER PRIMARY KEY,
        owner_email TEXT NOT NULL,
        store_id TEXT NOT NULL,
        service_id TEXT NOT NULL,
        booking_date TEXT NOT NULL,
        booking_time TEXT NOT NULL,
        created_at TEXT NOT NULL,
        sheet_written INTEGER NOT NULL DEFAULT 0,
        canceled_at TEXT,
        cancellation_sheet_written INTEGER NOT NULL DEFAULT 0
    )
"""


def booking_columns(db):
    return {column[1] for column in db.execute("PRAGMA table_info(sandbox_bookings)")}


def ensure_booking_table(db):
    db.execute(BOOKINGS_TABLE)
    if "canceled_at" not in booking_columns(db):
        db.execute("BEGIN IMMEDIATE")
        columns = booking_columns(db)
        if "canceled_at" not in columns:
            db.execute("ALTER TABLE sandbox_bookings RENAME TO sandbox_bookings_before_cancellations")
            db.execute(BOOKINGS_TABLE)
            if "store_id" in columns:
                store_column, parameters = "store_id", ()
            else:
                store_column, parameters = "?", (DEFAULT_STORE_ID,)

            db.execute(
                f"""
                INSERT INTO sandbox_bookings
                    (id, owner_email, store_id, service_id, booking_date, booking_time, created_at, sheet_written)
                SELECT id, owner_email, {store_column}, service_id, booking_date, booking_time, created_at, sheet_written
                FROM sandbox_bookings_before_cancellations
                """,
                parameters,
            )

    db.execute("""
        CREATE UNIQUE INDEX IF NOT EXISTS sandbox_bookings_active_slot
        ON sandbox_bookings (store_id, booking_date, booking_time)
        WHERE canceled_at IS NULL
    """)


def reserve_slot(email, service_id, date, time, store_id=DEFAULT_STORE_ID):
    with user_database() as db:
        ensure_booking_table(db)
        created = db.execute(
            """
            INSERT INTO sandbox_bookings
                (owner_email, store_id, service_id, booking_date, booking_time, created_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(store_id, booking_date, booking_time) WHERE canceled_at IS NULL DO NOTHING
            """,
            (email, store_id, service_id, date, time, datetime.now(timezone.utc).isoformat()),
        ).rowcount
        row = db.execute(
            """
            SELECT id, owner_email, service_id, created_at, sheet_written
            FROM sandbox_bookings
            WHERE store_id = ? AND booking_date = ? AND booking_time = ? AND canceled_at IS NULL
            """,
            (store_id, date, time),
        ).fetchone()
    return row, created == 1


def write_booking_ranges(ranges):
    spreadsheet_id = environ["SMS_SHEETS_SPREADSHEET_ID"].strip()
    key_path = Path(environ["SMS_SHEETS_CREDENTIALS"]).expanduser()
    credentials = Credentials.from_service_account_file(str(key_path), scopes=[SCOPE])
    url = f"https://sheets.googleapis.com/v4/spreadsheets/{spreadsheet_id}/values:batchUpdate"

    with AuthorizedSession(credentials, refresh_timeout=5, max_refresh_attempts=0) as session:
        response = session.post(
            url,
            json={"valueInputOption": "RAW", "data": ranges},
            timeout=8,
            max_allowed_time=15,
        )
        response.raise_for_status()


def write_booking(booking_id, service_id, date, time, created_at, owner_email, store_id=DEFAULT_STORE_ID):
    row = booking_id + 1
    values = [
        booking_id, CATALOG[store_id].name, SERVICES[service_id], date, time,
        STORE_ZONE, "confirmed", created_at, owner_email,
    ]
    write_booking_ranges([
        {"range": "Bookings!A1:I1", "values": [HEADERS]},
        {"range": f"Bookings!A{row}:I{row}", "values": [values]},
    ])
    with user_database() as db:
        ensure_booking_table(db)
        saved = db.execute(
            """
            UPDATE sandbox_bookings SET sheet_written = 1,
                cancellation_sheet_written = CASE
                    WHEN canceled_at IS NOT NULL THEN 0 ELSE cancellation_sheet_written
                END
            WHERE id = ?
            RETURNING canceled_at
            """,
            (booking_id,),
        ).fetchone()
    if saved is not None and saved[0] is not None:
        sync_canceled_booking(booking_id)


def sync_canceled_booking(booking_id):
    row = booking_id + 1
    write_booking_ranges([{"range": f"Bookings!G{row}", "values": [["canceled"]]}])
    with user_database() as db:
        db.execute(
            "UPDATE sandbox_bookings SET cancellation_sheet_written = 1 WHERE id = ? AND canceled_at IS NOT NULL",
            (booking_id,),
        )


@click.command("bookings-backfill-emails")
@with_appcontext
def backfill_booking_emails():
    with user_database() as db:
        ensure_booking_table(db)
        rows = db.execute(
            "SELECT id, owner_email FROM sandbox_bookings WHERE sheet_written = 1 ORDER BY id"
        ).fetchall()

    updates = [{"range": "Bookings!I1", "values": [["customer_email"]]}]
    updates.extend(
        {"range": f"Bookings!I{booking_id + 1}", "values": [[email]]}
        for booking_id, email in rows
    )
    for offset in range(0, len(updates), 50):
        write_booking_ranges(updates[offset:offset + 50])
    click.echo(f"Updated email for {len(rows)} booking(s).")


def send_booking_confirmation_sms(booking_id, owner_email, service_id, date, time, store):
    body = (
        f"OneConnect: Booking #{booking_id} confirmed at {store.name}. "
        f"{SERVICES[service_id]} on {date} at {time} ({STORE_ZONE})."
    )
    with user_database() as db:
        insert_sandbox_message(
            db, owner_email, f"{BOOKING_CONFIRMATION_PREFIX}{booking_id}", LINE_B, LINE_A, body
        )


@booking.post("")
@require_access_token
def create_booking():
    payload = request.get_json(silent=True)
    if not isinstance(payload, dict):
        return jsonify(error="Send a JSON object."), 400

    store = find_store(payload.get("store_id", DEFAULT_STORE_ID))
    if store is None:
        return jsonify(error="Store not found."), 404

    service_id = payload.get("service_id")
    date = payload.get("date")
    time = payload.get("time")
    if (
        not isinstance(service_id, str) or service_id not in SERVICES
        or date not in booking_dates() or time not in TIMES
    ):
        return jsonify(error="Choose a valid service, date, and time."), 400

    row, created = reserve_slot(g.account_email, service_id, date, time, store.id)
    booking_id, owner, saved_service, created_at, sheet_written = row
    if (owner, saved_service) != (g.account_email, service_id):
        return jsonify(error="That time is already booked."), 409

    if not sheet_written:
        try:
            write_booking(booking_id, service_id, date, time, created_at, owner, store.id)
        except (GoogleAuthError, RequestException, KeyError, OSError, ValueError) as error:
            response = getattr(error, "response", None)
            status = response.status_code if response is not None else "-"
            current_app.logger.warning(
                "Booking %s Sheets write failed: %s (%s)",
                booking_id, type(error).__name__, status,
            )
            return jsonify(error="Could not confirm the booking. Retry the same selection."), 503

    send_booking_confirmation_sms(booking_id, owner, service_id, date, time, store)

    return jsonify(
        booking_id=booking_id,
        store_id=store.id,
        store=store.name,
        service=SERVICES[service_id],
        date=date,
        time=time,
        status="confirmed",
    ), 201 if created else 200