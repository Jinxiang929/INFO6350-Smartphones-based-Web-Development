import hmac
import re
import secrets

from flask import Blueprint, current_app, jsonify, request

from repository.otp_repository import consume_challenge, discard_challenge, save_challenge
from services.mailgun_email import MailgunError, send_otp_email

email_otp_bp = Blueprint("email_otp", __name__)
OTP_KEY = secrets.token_bytes(32)
OTP_LIFETIME_SECONDS = 300


def otp_digest(challenge_id: str, code: str) -> bytes:
    message = f"{challenge_id}:{code}".encode("ascii")
    return hmac.digest(OTP_KEY, message, "sha256")


def start_email_verification(email: str):
    database = current_app.config["AUTH_DATABASE"]
    challenge_id = secrets.token_hex(24)
    code = f"{secrets.randbelow(1_000_000):06d}"
    save_challenge(
        database,
        challenge_id,
        email,
        otp_digest(challenge_id, code),
        OTP_LIFETIME_SECONDS,
    )

    try:
        send_otp_email(email, code, OTP_LIFETIME_SECONDS)
    except MailgunError as error:
        discard_challenge(database, challenge_id)
        current_app.logger.warning("OTP delivery failed: %s", error)
        return jsonify(error="Could not send the verification email. Try again."), 502

    return jsonify(
        status="otp_required",
        challenge_id=challenge_id,
        expires_in=OTP_LIFETIME_SECONDS,
    )


@email_otp_bp.post("/api/auth/verify-otp")
def verify_otp():
    payload = request.get_json(silent=True)
    if not isinstance(payload, dict):
        return jsonify(error="Send a JSON object with challenge_id and code."), 400

    challenge_id = payload.get("challenge_id")
    code = payload.get("code")
    if not isinstance(challenge_id, str) or not re.fullmatch(r"[0-9a-f]{48}", challenge_id):
        return jsonify(error="Invalid challenge_id."), 400
    if not isinstance(code, str) or not re.fullmatch(r"[0-9]{6}", code):
        return jsonify(error="Enter a six-digit code as a string."), 400

    email = consume_challenge(
        current_app.config["AUTH_DATABASE"],
        challenge_id,
        otp_digest(challenge_id, code),
    )
    if email is None:
        return jsonify(error="Invalid or expired code."), 401

    return jsonify(status="email_verified")