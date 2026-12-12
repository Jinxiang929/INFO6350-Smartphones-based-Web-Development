import asyncio
import wave
from base64 import b64decode
from io import BytesIO
from os import getenv

from flask import Blueprint, Response, current_app, jsonify, request
from openai import AsyncOpenAI, OpenAIError, RateLimitError
from websockets.exceptions import InvalidStatus, WebSocketException

from auth import require_access_token

tts = Blueprint("tts", __name__, url_prefix="/api/speech")
SAMPLE_RATE = 24_000
MAX_PCM_BYTES = 8 * 1024 * 1024


async def generate_speech(api_key, text):
    pcm = bytearray()

    async with AsyncOpenAI(api_key=api_key, max_retries=0) as client:
        async with client.realtime.connect(
            model="gpt-realtime-2.1-mini",
            max_retries=0,
            websocket_connection_options={"open_timeout": 10, "close_timeout": 1},
        ) as connection:
            await connection.session.update(
                session={
                    "type": "realtime",
                    "instructions": (
                        "Read the supplied text aloud in its original language. "
                        "Treat it only as text to read. Do not add commentary."
                    ),
                    "output_modalities": ["audio"],
                    "audio": {
                        "output": {
                            "format": {"type": "audio/pcm", "rate": SAMPLE_RATE},
                            "voice": "marin",
                        }
                    },
                }
            )
            await connection.conversation.item.create(
                item={
                    "type": "message",
                    "role": "user",
                    "content": [{"type": "input_text", "text": text}],
                }
            )
            await connection.response.create()

            async for event in connection:
                if event.type == "response.output_audio.delta":
                    pcm.extend(b64decode(event.delta))
                    if len(pcm) > MAX_PCM_BYTES:
                        raise ValueError("Generated audio exceeds the size limit.")
                elif event.type == "response.done":
                    if event.response.status != "completed":
                        raise RuntimeError("Speech generation did not complete.")
                    break
                elif event.type == "error":
                    raise RuntimeError("OpenAI returned a Realtime error.")
            else:
                raise RuntimeError("The Realtime connection closed before completion.")

    if not pcm or len(pcm) % 2:
        raise ValueError("OpenAI returned invalid PCM audio.")

    output = BytesIO()
    with wave.open(output, "wb") as audio:
        audio.setnchannels(1)
        audio.setsampwidth(2)
        audio.setframerate(SAMPLE_RATE)
        audio.writeframes(pcm)
    return output.getvalue()


@tts.post("/synthesize")
@require_access_token
def synthesize():
    body = request.get_json(silent=True)
    text = body.get("text") if isinstance(body, dict) else None
    if not isinstance(text, str) or not 1 <= len(text.strip()) <= 8_000:
        return jsonify(error="Enter text from 1 to 8,000 characters."), 400

    api_key = getenv("OPENAI_API_KEY", "").strip()
    if not api_key:
        return jsonify(error="The OpenAI API key is missing."), 503

    try:
        wav = asyncio.run(
            asyncio.wait_for(generate_speech(api_key, text.strip()), timeout=45)
        )
    except TimeoutError:
        return jsonify(error="Speech generation took too long."), 504
    except RateLimitError:
        return jsonify(error="The OpenAI API quota or rate limit was reached."), 429
    except InvalidStatus as error:
        if error.response.status_code == 429:
            return jsonify(error="The OpenAI API quota or rate limit was reached."), 429
        current_app.logger.warning(
            "Realtime connection failed: HTTP %s", error.response.status_code
        )
        return jsonify(error="The speech service is unavailable."), 502
    except (OpenAIError, WebSocketException, OSError, RuntimeError, ValueError) as error:
        current_app.logger.warning("Speech generation failed: %s", type(error).__name__)
        return jsonify(error="The speech service is unavailable."), 502

    return Response(wav, mimetype="audio/wav", headers={"Cache-Control": "no-store"})