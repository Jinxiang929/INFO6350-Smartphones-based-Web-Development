from io import BytesIO
from os import getenv

import qrcode
from flask import (
    Blueprint, abort, current_app, make_response, render_template_string,
    send_file, url_for,
)
from itsdangerous import BadData, SignatureExpired, URLSafeTimedSerializer
from qrcode.image.pure import PyPNGImage

from auth import user_database
from booking import SERVICES, ensure_booking_table
from store_catalog import CATALOG, STORE_ZONE

booking_preview = Blueprint("booking_preview", __name__)
PREVIEW_MAX_AGE = 60 * 60

PAGE = """<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>OneConnect Booking</title>
  <style>
    body { margin: 0; background: #f3f6fa; color: #1a2433; font: 16px system-ui; }
    main { max-width: 28rem; margin: 3rem auto; padding: 0 1.25rem; }
    dl { background: white; border: 1px solid #dbe2eb; border-radius: 12px; padding: 1.25rem; }
    dt { color: #526174; }
    dd { margin: 0.25rem 0 1rem; font-size: 1.125rem; font-weight: 600; }
    dd:last-child { margin-bottom: 0; }
  </style>
</head>
<body>
  <main>
    <h1>Booking details</h1>
    <dl>
      <dt>Store</dt><dd>{{ store }}</dd>
      <dt>Service</dt><dd>{{ service }}</dd>
      <dt>Date</dt><dd>{{ date }}</dd>
      <dt>Time</dt><dd>{{ time }}</dd>
      <dt>Time zone</dt><dd>{{ time_zone }}</dd>
    </dl>
  </main>
</body>
</html>"""


def preview_signer():
    return URLSafeTimedSerializer(
        current_app.secret_key,
        salt="oneconnect-booking-preview-v1",
    )


def booking_qr_response(booking_id):
    base_url = getenv("BOOKING_QR_PUBLIC_BASE_URL", "").strip().rstrip("/")
    if not base_url.startswith(("http://", "https://")):
        abort(503, description="Set BOOKING_QR_PUBLIC_BASE_URL in backend/.env.")

    token = preview_signer().dumps(booking_id)
    path = url_for("booking_preview.show_booking", token=token)
    image = qrcode.make(f"{base_url}{path}", image_factory=PyPNGImage, box_size=8, border=4)

    buffer = BytesIO()
    image.save(buffer)
    buffer.seek(0)

    response = send_file(buffer, mimetype="image/png", download_name="booking-qr.png")
    response.headers["Cache-Control"] = "private, no-store"
    return response


@booking_preview.get("/booking-preview/<token>")
def show_booking(token):
    if not current_app.secret_key:
        abort(503)

    try:
        booking_id = preview_signer().loads(token, max_age=PREVIEW_MAX_AGE)
    except SignatureExpired:
        abort(410, description="This link expired. Refresh the QR code in OneConnect.")
    except BadData:
        abort(404)

    if type(booking_id) is not int or booking_id < 1:
        abort(404)

    with user_database() as db:
        ensure_booking_table(db)
        row = db.execute(
            """
            SELECT b.store_id, b.service_id, b.booking_date, b.booking_time
            FROM sandbox_bookings AS b
            JOIN sandbox_booking_payments AS p ON p.booking_id = b.id
            WHERE b.id = ? AND b.sheet_written = 1 AND p.payment_intent IS NOT NULL
            """,
            (booking_id,),
        ).fetchone()

    if row is None:
        abort(404)

    store_id, service_id, date, time = row
    response = make_response(render_template_string(
        PAGE,
        store=CATALOG[store_id].name,
        service=SERVICES.get(service_id, service_id),
        date=date,
        time=time,
        time_zone=STORE_ZONE,
    ))
    response.headers["Cache-Control"] = "private, no-store"
    response.headers["Referrer-Policy"] = "no-referrer"
    return response
