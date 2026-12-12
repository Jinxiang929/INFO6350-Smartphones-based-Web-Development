import json
from os import getenv

from flask import Blueprint, current_app, jsonify, request
from openai import APITimeoutError, OpenAI, OpenAIError, RateLimitError

from auth import require_access_token
from store_catalog import CATALOG, DEFAULT_STORE_ID

chat = Blueprint("chat", __name__, url_prefix="/api")
DEFAULT_STORE = CATALOG[DEFAULT_STORE_ID]
CHAT_INSTRUCTIONS = (
    "You are OneConnect's in-app help assistant. Answer concisely in the user's language. "
    "In Explore, customers can choose a demo store, then select a service, date, and time. "
    "My Appointments in Explore shows existing appointments and their payment status. "
    "The booking confirmation screen is the place to pay through Stripe and view the booking QR code after payment. "
    "Messages contains Sandbox SMS conversations and booking and payment confirmations. "
    "Help supports text chat, voice input, spoken replies, and translation. "
    "The demo services are Consultation and Fitting Appointment. "
    "Guide the user to the relevant screen. Do not claim to access their bookings, "
    "availability, payment status, or messages, or to perform actions on their behalf. "
    f"The booking shortcut opens {DEFAULT_STORE.name} in {DEFAULT_STORE.city}. "
    "Choose the action that matches the user's primary request. "
    "Use book_appointment when the user wants to start a new appointment and either "
    "has not named a store or wants the store opened by the booking shortcut. "
    "Name that store and explain that the user can select a service, date, and time. "
    "If the user wants to book at a different store, use none and guide them to select it in Explore. "
    "Use view_appointments when the user asks to see, find, or open their own existing appointments. "
    "For example, 'show my appointments' and 'where can I see my bookings?' use view_appointments. "
    "Tell the user they can tap View My Appointments to see their appointments. "
    "Use none for other questions, including requests to cancel or pay for an appointment."
)
CHAT_RESPONSE_FORMAT = {
    "type": "json_schema",
    "name": "oneconnect_chat_reply",
    "strict": True,
    "schema": {
        "type": "object",
        "properties": {
            "reply": {"type": "string"},
            "action": {
                "type": "string",
                "enum": ["book_appointment", "view_appointments", "none"],
            },
        },
        "required": ["reply", "action"],
        "additionalProperties": False,
    },
}


@chat.post("/chat")
@require_access_token
def send_chat_message():
    body = request.get_json(silent=True)
    message = body.get("message") if isinstance(body, dict) else None
    if not isinstance(message, str) or not 1 <= len(message.strip()) <= 2_000:
        return jsonify(error="Enter a message from 1 to 2,000 characters."), 400

    api_key = getenv("OPENAI_API_KEY", "").strip()
    if not api_key:
        return jsonify(error="The OpenAI API key is missing."), 503

    model = getenv("OPENAI_MODEL", "").strip() or "gpt-4.1-mini"

    try:
        with OpenAI(api_key=api_key, timeout=15.0, max_retries=0) as client:
            response = client.responses.create(
                model=model,
                instructions=CHAT_INSTRUCTIONS,
                input=message.strip(),
                text={"format": CHAT_RESPONSE_FORMAT},
                max_output_tokens=350,
                store=False,
            )
    except APITimeoutError:
        return jsonify(error="OpenAI took too long to respond."), 504
    except RateLimitError:
        return jsonify(error="The OpenAI API quota or rate limit was reached."), 429
    except OpenAIError as error:
        current_app.logger.warning("OpenAI chat failed: %s", type(error).__name__)
        return jsonify(error="The AI service is unavailable."), 502

    try:
        result = json.loads(response.output_text)
    except json.JSONDecodeError:
        return jsonify(error="The AI service returned an invalid reply."), 502

    reply = result.get("reply") if isinstance(result, dict) else None
    if not isinstance(reply, str) or not reply.strip():
        return jsonify(error="The AI service returned an empty reply."), 502

    action = result.get("action")
    return jsonify(
        reply=reply.strip(),
        booking_store_id=DEFAULT_STORE_ID if action == "book_appointment" else None,
        view_appointments=action == "view_appointments",
    )
