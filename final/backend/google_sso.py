import re
import secrets
from functools import partial
from time import time

from flask import Blueprint, current_app, jsonify, request
from google.auth.exceptions import GoogleAuthError, TransportError
from google.auth.transport.requests import Request
from google.oauth2 import id_token
from requests import Session

from auth import normalize_email, start_email_verification, user_database

google_sso = Blueprint("google_sso", __name__, url_prefix="/api/auth")
GOOGLE_NONCE_LIFETIME_SECONDS = 300


@google_sso.post("/google/nonce")
def create_google_nonce():
    client_id = current_app.config["GOOGLE_WEB_CLIENT_ID"]
    if not client_id or not current_app.secret_key:
        return jsonify(error="Google sign-in is not configured."), 503

    nonce = secrets.token_urlsafe(32)
    now = int(time())
    with user_database() as db:
        db.execute("DELETE FROM google_login_nonces WHERE expires_at <= ?", (now,))
        db.execute(
            "INSERT INTO google_login_nonces (nonce, expires_at) VALUES (?, ?)",
            (nonce, now + GOOGLE_NONCE_LIFETIME_SECONDS),
        )

    return jsonify(nonce=nonce, server_client_id=client_id)


@google_sso.post("/google")
def google_login():
    client_id = current_app.config["GOOGLE_WEB_CLIENT_ID"]
    if not client_id or not current_app.secret_key:
        return jsonify(error="Google sign-in is not configured."), 503

    body = request.get_json(silent=True)
    token = body.get("id_token") if isinstance(body, dict) else None
    if not isinstance(token, str) or not 1 <= len(token) <= 8192:
        return jsonify(error="A Google ID token is required."), 400

    try:
        with Session() as session:
            google_request = partial(Request(session=session), timeout=5)
            claims = id_token.verify_oauth2_token(token, google_request, client_id)
    except TransportError:
        return jsonify(error="Could not contact Google to verify the ID token."), 503
    except (ValueError, GoogleAuthError):
        return jsonify(error="Invalid Google ID token."), 401

    email = normalize_email(claims.get("email"))
    nonce = claims.get("nonce")
    if (
        email is None
        or claims.get("email_verified") is not True
        or not claims.get("sub")
        or not isinstance(nonce, str)
        or not re.fullmatch(r"[A-Za-z0-9_-]{43}", nonce)
    ):
        return jsonify(error="Google sign-in could not be verified."), 401

    with user_database() as db:
        used = db.execute(
            "DELETE FROM google_login_nonces WHERE nonce = ? AND expires_at > ?",
            (nonce, int(time())),
        ).rowcount

    if used != 1:
        return jsonify(error="Google sign-in expired or was already used."), 401

    return start_email_verification(email)