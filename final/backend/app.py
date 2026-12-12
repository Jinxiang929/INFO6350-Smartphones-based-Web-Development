from os import environ
from pathlib import Path

from dotenv import load_dotenv
from flask import Flask, jsonify

from auth import auth
from google_sso import google_sso
from chat import chat
from speech import speech
from tts import tts
from translation import translation
from sms_gateway import sms_gateway
from sms_agent import run_sms_agent
from sms_sheets import run_sms_sheets_sync
from booking import backfill_booking_emails, booking
from payments import payments
from booking_qr import booking_preview
from stores import stores

load_dotenv(Path(__file__).with_name(".env"))

app = Flask(__name__)
app.config["SECRET_KEY"] = environ.get("ONECONNECT_SECRET_KEY")
app.config["GOOGLE_WEB_CLIENT_ID"] = environ.get("GOOGLE_WEB_CLIENT_ID", "").strip()
app.register_blueprint(auth)
app.register_blueprint(google_sso)
app.register_blueprint(chat)
app.register_blueprint(speech)
app.register_blueprint(tts)
app.register_blueprint(translation)
app.register_blueprint(sms_gateway)
app.cli.add_command(run_sms_agent)
app.cli.add_command(run_sms_sheets_sync)
app.register_blueprint(booking)
app.cli.add_command(backfill_booking_emails)
app.register_blueprint(payments)
app.register_blueprint(booking_preview)
app.register_blueprint(stores)


@app.get("/api/health")
def health():
    return jsonify(status="ok", service="OneConnect")