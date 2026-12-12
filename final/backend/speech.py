from os import getenv

from flask import Blueprint, current_app, jsonify, request
from openai import APITimeoutError, BadRequestError, OpenAI, OpenAIError, RateLimitError
from werkzeug.exceptions import RequestEntityTooLarge

from auth import require_access_token

speech = Blueprint("speech", __name__, url_prefix="/api/speech")
MAX_UPLOAD_BYTES = 5 * 1024 * 1024


@speech.post("/transcribe")
@require_access_token
def transcribe_audio():
    request.max_content_length = MAX_UPLOAD_BYTES
    try:
        audio = request.files.get("audio")
    except RequestEntityTooLarge:
        return jsonify(error="The recording is too large."), 413

    if audio is None or not audio.filename:
        return jsonify(error="An audio file is required."), 400
    if not audio.filename.lower().endswith(".m4a"):
        return jsonify(error="Upload an M4A recording."), 415

    recording = audio.read()
    if not recording:
        return jsonify(error="The recording is empty."), 400

    api_key = getenv("OPENAI_API_KEY", "").strip()
    if not api_key:
        return jsonify(error="The OpenAI API key is missing."), 503

    try:
        with OpenAI(api_key=api_key, timeout=40.0, max_retries=0) as client:
            result = client.audio.transcriptions.create(
                model="gpt-transcribe",
                file=("recording.m4a", recording, "audio/mp4"),
                response_format="json",
            )
    except BadRequestError:
        return jsonify(error="OpenAI could not read the recording."), 422
    except APITimeoutError:
        return jsonify(error="Transcription took too long."), 504
    except RateLimitError:
        return jsonify(error="The OpenAI API quota or rate limit was reached."), 429
    except OpenAIError as error:
        current_app.logger.warning("Transcription failed: %s", type(error).__name__)
        return jsonify(error="The transcription service is unavailable."), 502

    text = result.text.strip()
    if not text:
        return jsonify(error="No speech was detected."), 422

    return jsonify(text=text)