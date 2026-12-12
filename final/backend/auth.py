import re
import sqlite3
from contextlib import closing, contextmanager
from hashlib import sha256
from pathlib import Path

import click
from flask import Blueprint, current_app, g, jsonify, request
from werkzeug.security import check_password_hash, generate_password_hash

import hmac
import secrets
from time import time

from mailgun_email import MailgunError, send_otp_email
import jwt
from functools import wraps

OTP_LIFETIME_SECONDS = 300
OTP_SEND_COOLDOWN_SECONDS = 30
OTP_CHALLENGE_LIFETIME_SECONDS = 600
OTP_MAX_RESENDS = 3

auth = Blueprint("auth", __name__, url_prefix="/api/auth", cli_group=None)
ACCESS_TOKEN_MAX_AGE = 60 * 60
DUMMY_PASSWORD_HASH = generate_password_hash("unused-demo-password")


@contextmanager
def user_database():
    instance_path = Path(current_app.instance_path)
    instance_path.mkdir(parents=True, exist_ok=True)

    with closing(sqlite3.connect(instance_path / "oneconnect.sqlite3")) as db, db:
        db.execute("""
            CREATE TABLE IF NOT EXISTS users (
                email TEXT PRIMARY KEY NOT NULL,
                password_hash TEXT NOT NULL
            )
        """)
        db.execute("""
            CREATE TABLE IF NOT EXISTS google_login_nonces (
                nonce TEXT PRIMARY KEY NOT NULL,
                expires_at INTEGER NOT NULL
            )
        """)
        db.execute("""
            CREATE TABLE IF NOT EXISTS email_challenges (
                challenge_id TEXT PRIMARY KEY NOT NULL,
                email TEXT NOT NULL UNIQUE,
                code_digest BLOB NOT NULL,
                created_at INTEGER NOT NULL,
                expires_at INTEGER NOT NULL,
                attempts_left INTEGER NOT NULL DEFAULT 5
            )
        """)
        db.execute("""
            CREATE TABLE IF NOT EXISTS revoked_access_tokens (
                token_digest BLOB PRIMARY KEY NOT NULL,
                expires_at INTEGER NOT NULL
            )
        """)
        yield db


def normalize_email(value):
    if not isinstance(value, str):
        return None

    email = value.strip().casefold()
    if len(email) > 254 or not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", email):
        return None
    return email


def valid_password(value):
    return isinstance(value, str) and 12 <= len(value) <= 128


def jwt_signing_key():
    return hmac.digest(
        current_app.secret_key.encode("utf-8"),
        b"oneconnect-jwt-signing-key-v1",
        "sha256",
    )


def issue_access_token(email):
    now = int(time())
    return jwt.encode(
        {
            "sub": email,
            "iss": "oneconnect",
            "aud": "oneconnect-android",
            "iat": now,
            "exp": now + ACCESS_TOKEN_MAX_AGE,
            "jti": secrets.token_hex(16),
        },
        jwt_signing_key(),
        algorithm="HS256",
    )


@auth.cli.command("create-user")
@click.option("--email", required=True)
@click.password_option()
def create_user(email, password):
    email = normalize_email(email)
    if email is None or not valid_password(password):
        raise click.ClickException("Enter a valid email and a 12-128 character password.")

    password_hash = generate_password_hash(password)
    with user_database() as db:
        result = db.execute(
            "INSERT INTO users (email, password_hash) VALUES (?, ?) "
            "ON CONFLICT(email) DO NOTHING",
            (email, password_hash),
        )
        if result.rowcount != 1:
            raise click.ClickException("That account already exists.")

    click.echo(f"Created account for {email}.")


@auth.post("/login")
def login():
    if not current_app.secret_key:
        return jsonify(error="Authentication is not configured."), 503

    body = request.get_json(silent=True)
    if not isinstance(body, dict):
        return jsonify(error="Send a JSON object with email and password."), 400

    email = normalize_email(body.get("email"))
    password = body.get("password")
    if email is None or not valid_password(password):
        return jsonify(error="Invalid email or password."), 401

    with user_database() as db:
        row = db.execute(
            "SELECT password_hash FROM users WHERE email = ?", (email,)
        ).fetchone()

    password_hash = row[0] if row else DUMMY_PASSWORD_HASH
    if not check_password_hash(password_hash, password) or row is None:
        return jsonify(error="Invalid email or password."), 401

    return start_email_verification(email)

def otp_digest(challenge_id, code):
    key = current_app.secret_key.encode("utf-8")
    data = f"oneconnect-email-otp:{challenge_id}:{code}".encode("ascii")
    return hmac.digest(key, data, "sha256")


def ensure_email_resend_columns(db):
    columns = {column[1] for column in db.execute("PRAGMA table_info(email_challenges)")}
    if "last_send_at" not in columns:
        db.execute("ALTER TABLE email_challenges ADD COLUMN last_send_at INTEGER")
    if "resends_used" not in columns:
        db.execute("ALTER TABLE email_challenges ADD COLUMN resends_used INTEGER NOT NULL DEFAULT 0")


def mfa_signing_key():
    return hmac.digest(
        current_app.secret_key.encode("utf-8"),
        b"oneconnect-email-mfa-resend-v1",
        "sha256",
    )


def cooldown_remaining(last_send_at):
    return max(0, last_send_at + OTP_SEND_COOLDOWN_SECONDS - int(time()))


def cooldown_response(seconds):
    return (
        jsonify(error="Wait before requesting another code."),
        429,
        {"Retry-After": str(seconds)},
    )


def deliver_otp(email, code, expires_in):
    try:
        send_otp_email(email, code, expires_in)
    except MailgunError as error:
        current_app.logger.warning("Verification email failed: %s", error)
        return False
    return True


def start_email_verification(email):
    challenge_id = secrets.token_hex(24)
    code = f"{secrets.randbelow(1_000_000):06d}"

    with user_database() as db:
        db.execute("BEGIN IMMEDIATE")
        ensure_email_resend_columns(db)
        now = int(time())
        previous = db.execute(
            "SELECT COALESCE(last_send_at, created_at) FROM email_challenges WHERE email = ?",
            (email,),
        ).fetchone()
        if previous and (wait := cooldown_remaining(previous[0])):
            return cooldown_response(wait)

        db.execute(
            "DELETE FROM email_challenges WHERE email = ? OR created_at <= ?",
            (email, now - OTP_CHALLENGE_LIFETIME_SECONDS),
        )
        db.execute(
            """
            INSERT INTO email_challenges
                (challenge_id, email, code_digest, created_at, expires_at, last_send_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """,
            (challenge_id, email, otp_digest(challenge_id, code), now, now + OTP_LIFETIME_SECONDS, now),
        )

    resend_token = jwt.encode(
        {
            "sub": challenge_id,
            "iss": "oneconnect",
            "aud": "oneconnect-email-mfa",
            "iat": now,
            "exp": now + OTP_CHALLENGE_LIFETIME_SECONDS,
        },
        mfa_signing_key(),
        algorithm="HS256",
    )
    email_sent = deliver_otp(email, code, OTP_LIFETIME_SECONDS)
    return jsonify(
        status="otp_required",
        email=email,
        challenge_id=challenge_id,
        resend_token=resend_token,
        email_sent=email_sent,
        resend_after_seconds=cooldown_remaining(now),
    )


@auth.post("/resend-otp")
def resend_otp():
    if not current_app.secret_key:
        return jsonify(error="Authentication is not configured."), 503

    authorization = request.authorization
    if authorization is None or authorization.type != "bearer" or not authorization.token:
        return jsonify(error="An email verification token is required."), 401

    try:
        claims = jwt.decode(
            authorization.token,
            mfa_signing_key(),
            algorithms=["HS256"],
            issuer="oneconnect",
            audience="oneconnect-email-mfa",
            options={"require": ["sub", "iss", "aud", "iat", "exp"]},
        )
    except jwt.InvalidTokenError:
        return jsonify(error="This verification session is invalid or expired. Sign in again."), 401

    challenge_id = claims["sub"]
    deadline = int(claims["exp"])
    with user_database() as db:
        db.execute("BEGIN IMMEDIATE")
        ensure_email_resend_columns(db)
        row = db.execute(
            """
            SELECT email, code_digest, attempts_left, COALESCE(last_send_at, created_at), resends_used
            FROM email_challenges WHERE challenge_id = ?
            """,
            (challenge_id,),
        ).fetchone()
        if row is None or row[2] <= 0:
            return jsonify(error="This verification session has ended. Sign in again."), 410

        email, previous_digest, _, last_send_at, resends_used = row
        now = int(time())
        expires_in = min(OTP_LIFETIME_SECONDS, deadline - now)
        if resends_used >= OTP_MAX_RESENDS or expires_in < 60:
            return jsonify(error="You cannot request more codes for this session."), 429
        if wait := cooldown_remaining(last_send_at):
            return cooldown_response(wait)

        code = f"{secrets.randbelow(1_000_000):06d}"
        digest = otp_digest(challenge_id, code)
        while hmac.compare_digest(digest, previous_digest):
            code = f"{secrets.randbelow(1_000_000):06d}"
            digest = otp_digest(challenge_id, code)

        db.execute(
            """
            UPDATE email_challenges
            SET last_send_at = ?, resends_used = resends_used + 1
            WHERE challenge_id = ?
            """,
            (now, challenge_id),
        )

    if not deliver_otp(email, code, expires_in):
        wait = cooldown_remaining(now)
        return (
            jsonify(error="Could not send another code."),
            502,
            {"Retry-After": str(wait)},
        )

    with user_database() as db:
        saved = db.execute(
            """
            UPDATE email_challenges SET code_digest = ?, expires_at = ?
            WHERE challenge_id = ? AND last_send_at = ? AND attempts_left > 0
            """,
            (digest, now + expires_in, challenge_id, now),
        ).rowcount
    if not saved:
        return jsonify(error="This verification session changed. Sign in again."), 410

    return jsonify(
        resend_after_seconds=cooldown_remaining(now),
        resends_remaining=OTP_MAX_RESENDS - resends_used - 1,
    )


@auth.post("/verify-otp")
def verify_otp():
    if not current_app.secret_key:
        return jsonify(error="Authentication is not configured."), 503

    body = request.get_json(silent=True)
    if not isinstance(body, dict):
        return jsonify(error="Send a JSON object with challenge_id and code."), 400

    challenge_id = body.get("challenge_id")
    code = body.get("code")
    if not isinstance(challenge_id, str) or not re.fullmatch(r"[0-9a-f]{48}", challenge_id):
        return jsonify(error="Invalid challenge ID."), 400
    if not isinstance(code, str) or not re.fullmatch(r"[0-9]{6}", code):
        return jsonify(error="Enter a six-digit verification code."), 400

    with user_database() as db:
        db.execute("BEGIN IMMEDIATE")
        row = db.execute(
            """
            SELECT email, code_digest, expires_at, attempts_left
            FROM email_challenges WHERE challenge_id = ?
            """,
            (challenge_id,),
        ).fetchone()
        if row is None:
            return jsonify(error="This code is no longer valid. Sign in again."), 410

        email, expected_digest, expires_at, attempts_left = row
        if attempts_left <= 0:
            return jsonify(error="This code is no longer valid. Sign in again."), 410
        if expires_at <= time():
            return jsonify(error="This code expired. Request a new code."), 409

        matches = hmac.compare_digest(expected_digest, otp_digest(challenge_id, code))
        remaining_attempts = 0 if matches else attempts_left - 1
        db.execute(
            "UPDATE email_challenges SET attempts_left = ? WHERE challenge_id = ?",
            (remaining_attempts, challenge_id),
        )

    if not matches:
        if remaining_attempts == 0:
            return jsonify(error="This code is no longer valid. Sign in again."), 410
        return jsonify(error="Incorrect verification code."), 401

    access_token = issue_access_token(email)
    return jsonify(email=email, access_token=access_token)


def require_access_token(view):
    @wraps(view)
    def protected_view(*args, **kwargs):
        if not current_app.secret_key:
            return jsonify(error="Authentication is not configured."), 503

        authorization = request.authorization
        if (
            authorization is None
            or authorization.type != "bearer"
            or not authorization.token
        ):
            return jsonify(error="A bearer token is required."), 401

        try:
            claims = jwt.decode(
                authorization.token,
                jwt_signing_key(),
                algorithms=["HS256"],
                issuer="oneconnect",
                audience="oneconnect-android",
                options={"require": ["sub", "iss", "aud", "iat", "exp"]},
            )
        except jwt.InvalidTokenError:
            return jsonify(error="Invalid or expired access token."), 401

        # The signed header and payload identify the token independently of signature encoding.
        signed_content = authorization.token.rsplit(".", 1)[0]
        token_digest = sha256(signed_content.encode("ascii")).digest()
        with user_database() as db:
            revoked = db.execute(
                "SELECT 1 FROM revoked_access_tokens WHERE token_digest = ?",
                (token_digest,),
            ).fetchone()
        if revoked:
            return jsonify(error="This access token has been signed out."), 401

        g.account_email = claims["sub"]
        g.access_token_digest = token_digest
        g.access_token_expires_at = int(claims["exp"])
        return view(*args, **kwargs)

    return protected_view


@auth.post("/logout")
@require_access_token
def logout():
    with user_database() as db:
        db.execute("DELETE FROM revoked_access_tokens WHERE expires_at <= ?", (int(time()),))
        db.execute(
            """
            INSERT INTO revoked_access_tokens (token_digest, expires_at)
            VALUES (?, ?)
            ON CONFLICT(token_digest) DO NOTHING
            """,
            (g.access_token_digest, g.access_token_expires_at),
        )
    return "", 204


@auth.get("/me")
@require_access_token
def get_profile():
    return jsonify(email=g.account_email)
