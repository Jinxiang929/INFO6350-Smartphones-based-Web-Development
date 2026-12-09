import os
from urllib.parse import quote

import requests

MAILGUN_BASE_URLS = {
    "US": "https://api.mailgun.net",
    "EU": "https://api.eu.mailgun.net",
    "AU": "https://api.au.mailgun.net",
}


class MailgunError(RuntimeError):
    pass


def send_otp_email(recipient: str, code: str, expires_in: int) -> None:
    domain = os.getenv("MAILGUN_DOMAIN", "").strip()
    api_key = os.getenv("MAILGUN_API_KEY", "").strip()
    region = os.getenv("MAILGUN_REGION", "US").strip().upper()
    base_url = MAILGUN_BASE_URLS.get(region)

    if not domain or not api_key or base_url is None:
        raise MailgunError("Check MAILGUN_DOMAIN, MAILGUN_API_KEY and MAILGUN_REGION.")

    fields = {
        "from": f"Week11 <postmaster@{domain}>",
        "to": recipient,
        "subject": "Week11 sign-in code",
        "text": (
            f"Your Week11 sign-in code is {code}.\n"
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