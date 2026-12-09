from email.errors import HeaderParseError
from email.headerregistry import Address
from pathlib import Path
from dotenv import load_dotenv

import click
from flask import Flask, jsonify, request
from werkzeug.security import check_password_hash, generate_password_hash

from repository.user_repository import (
    create_user,
    find_password_hash,
    initialize_database,
)
from repository.otp_repository import initialize_otp_table
from routes.email_otp import email_otp_bp, start_email_verification

load_dotenv(Path(__file__).with_name(".env"))

app = Flask(__name__)
DATABASE = Path(app.instance_path) / "users.sqlite3"
DUMMY_PASSWORD_HASH = generate_password_hash("unused-placeholder-password")
initialize_database(DATABASE)

app.config["AUTH_DATABASE"] = DATABASE
initialize_otp_table(DATABASE)
app.register_blueprint(email_otp_bp)


def normalize_email(value: object) -> str | None:
    if not isinstance(value, str):
        return None

    email = value.strip().lower()
    if not email.isascii() or len(email) > 254:
        return None

    try:
        address = Address(addr_spec=email)
    except (ValueError, HeaderParseError, IndexError):
        return None

    if not address.username or "." not in address.domain:
        return None
    return email


def valid_password(value: object) -> bool:
    return isinstance(value, str) and 12 <= len(value) <= 128 and value.isprintable()


@app.cli.command("create-user")
@click.option("--email", prompt="Email")
def create_user_command(email: str) -> None:
    normalized_email = normalize_email(email)
    if normalized_email is None:
        raise click.ClickException("Enter a valid email address.")

    password = click.prompt("Password", hide_input=True, confirmation_prompt=True)
    if not valid_password(password):
        raise click.ClickException("Use 12 to 128 printable characters.")

    password_hash = generate_password_hash(password)
    if not create_user(DATABASE, normalized_email, password_hash):
        raise click.ClickException("This email already has an account.")

    click.echo(f"Created user: {normalized_email}")


@app.get("/api/health")
def health():
    return jsonify(status="ok")


@app.post("/api/auth/login")
def login():
    payload = request.get_json(silent=True)
    if not isinstance(payload, dict):
        return jsonify(error="Send a JSON object with email and password."), 400

    email = normalize_email(payload.get("email"))
    password = payload.get("password")
    if email is None or not valid_password(password):
        return jsonify(error="Enter an email and a password of 12 to 128 characters."), 400

    stored_hash = find_password_hash(DATABASE, email)
    password_matches = check_password_hash(stored_hash or DUMMY_PASSWORD_HASH, password)
    if stored_hash is None or not password_matches:
        return jsonify(error="Invalid email or password."), 401

    return start_email_verification(email)


if __name__ == "__main__":
    app.run(host="127.0.0.1", port=5001)