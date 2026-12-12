import os
from urllib.parse import quote

import requests

import smtplib
import ssl
from email.message import EmailMessage

MAILGUN_BASE_URLS = {
    "US": "https://api.mailgun.net",
    "EU": "https://api.eu.mailgun.net",
    "AU": "https://api.au.mailgun.net",
}


class MailgunError(RuntimeError):
    pass


def send_otp_email(recipient: str, code: str, expires_in: int) -> None:
    
    mode = os.getenv("OTP_MAIL_MODE", "mailgun").strip().lower()

    if mode in {"gmail", "console"}:
        sender = os.getenv("GMAIL_SMTP_USER", "").strip()
        if not sender or recipient.casefold() != sender.casefold():
            raise MailgunError("Use the configured Gmail address for OneConnect login.")

        if mode == "console":
            print(f"OneConnect local demo verification code: {code}", flush=True)
            return

        password = "".join(os.getenv("GMAIL_APP_PASSWORD", "").split())
        if not password:
            raise MailgunError("Set GMAIL_APP_PASSWORD in backend/.env.")

        message = EmailMessage()
        message["From"] = sender
        message["To"] = recipient
        message["Subject"] = "OneConnect sign-in code"
        message.set_content(f"Your OneConnect sign-in code is {code}.")

        try:
            with smtplib.SMTP_SSL(
                "smtp.gmail.com", 465, timeout=8, context=ssl.create_default_context()
            ) as smtp:
                smtp.login(sender, password)
                smtp.send_message(message)
        except smtplib.SMTPResponseException as error:
            raise MailgunError(f"Gmail SMTP returned {error.smtp_code}.") from error
        except (OSError, smtplib.SMTPException) as error:
            raise MailgunError("Could not connect to Gmail SMTP.") from error
        return
    
    domain = os.getenv("MAILGUN_DOMAIN", "").strip()
    api_key = os.getenv("MAILGUN_API_KEY", "").strip()
    region = os.getenv("MAILGUN_REGION", "US").strip().upper()
    base_url = MAILGUN_BASE_URLS.get(region)

    if not domain or not api_key or base_url is None:
        raise MailgunError("Check MAILGUN_DOMAIN, MAILGUN_API_KEY and MAILGUN_REGION.")

    fields = {
        "from": f"OneConnect <postmaster@{domain}>",
        "to": recipient,
        "subject": "OneConnect sign-in code",
        "text": (
            f"Your OneConnect sign-in code is {code}.\n"
            f"It expires in {expires_in // 60} minutes."
        ),
        "o:tracking": "no",
    }

    try:
        response = requests.post(
            f"{base_url}/v3/{quote(domain, safe='')}/messages",
            auth=("api", api_key),
            files={name: (None, value) for name, value in fields.items()},
            timeout=(3, 10),
            allow_redirects=False,
        )
    except requests.RequestException as error:
        raise MailgunError("Mailgun network request failed.") from error

    if response.status_code != 200:
        raise MailgunError(f"Mailgun returned HTTP {response.status_code}.")