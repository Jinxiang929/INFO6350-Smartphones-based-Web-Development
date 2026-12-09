# MFAEmail

MFAEmail is a Week 11 Android demo of two-step authentication. The user signs in with an email address and password, receives a six-digit code through Mailgun, and enters it in the app. The app displays **Email verified** after Flask accepts the code.

## Project structure

| Directory | Purpose |
| --- | --- |
| [`backend/`](backend/) | Python Flask API, SQLite user and verification challenge storage, and Mailgun email delivery |
| [`android/`](android/) | Kotlin and Jetpack Compose app organized into `model`, `network`, `repository`, `viewmodel`, and `ui` packages |

## 1. Configure Mailgun Sandbox

1. In Mailgun, select your Sandbox domain and add your test email address under **Authorized Recipients**.
2. Open the invitation in that mailbox and confirm it. Mailgun Sandbox sends to confirmed recipients. [Mailgun Sandbox guide](https://documentation.mailgun.com/docs/mailgun/user-manual/domains/domains-sandbox)
3. Create a Domain Sending Key and save it in `week11/backend/.env` with your Sandbox domain and its region. The values below are placeholders. [Mailgun API key guide](https://documentation.mailgun.com/docs/mailgun/user-manual/api-key-mgmt/rbac-mgmt)

```dotenv
MAILGUN_REGION=US
MAILGUN_DOMAIN=sandboxYOUR_ID.mailgun.org
MAILGUN_API_KEY=YOUR_DOMAIN_SENDING_KEY
```

The repository ignores `.env` and the local SQLite database. Mailgun manages the Sandbox sending domain. Gmail's **Show original** menu displays the authentication results for a received message. [Gmail message header guide](https://support.google.com/mail/answer/29436)

## 2. Start the Flask backend

From the repository root, create the virtual environment if `.venv` does not already exist. Use Python 3.13 and `uv`.

```bash
uv venv --python 3.13 .venv
```

Install the backend dependencies into that environment, then create a local account with the same email address you confirmed in Mailgun. The command prompts for a new app password of 12 to 128 printable characters.

```bash
uv pip install --python .venv/bin/python -r week11/backend/requirements.txt
cd week11/backend
../../.venv/bin/python -m flask --app app create-user --email 'your-address@example.com'
../../.venv/bin/python app.py
```

Keep Flask running on `127.0.0.1:5001`. In a second terminal, check the API.

```bash
curl http://127.0.0.1:5001/api/health
```

The expected response is `{"status":"ok"}`.

## 3. Run the Android app

1. Open `week11/android` in Android Studio and let Gradle sync. The project compiles against Android SDK 37 and supports devices running API 26 or later.
2. Start one Android emulator. With Flask still running, forward port `5001` from the emulator to the development machine. You can use the full path to `adb` in the Android SDK's `platform-tools` directory. [ADB reverse port forwarding](https://developer.android.com/develop/ui/views/layout/webapps/access-local-server#set_up_reverse_port_forwarding_with_adb)

   ```bash
   adb -e reverse tcp:5001 tcp:5001
   ```

3. Run the app's **debug** build in Android Studio. Its network security configuration permits local HTTP to `127.0.0.1` for the Flask connection.
4. Sign in with the local app account and tap **Send verification code**. Open the latest email titled **Week11 sign-in code**, enter the six digits in the app, and tap **Verify email**. The success screen shows **Email verified**.

## API and verification behavior

| Endpoint | Successful result |
| --- | --- |
| `GET /api/health` | `200` with `status: ok` |
| `POST /api/auth/login` | Checks `email` and `password`, sends a code, and returns `status: otp_required`, `challenge_id`, and `expires_in` |
| `POST /api/auth/verify-otp` | Checks `challenge_id` and the six-digit `code`, then returns `status: email_verified` |

Flask stores password hashes and a keyed digest of each code. A code expires after five minutes, becomes invalid after five incorrect attempts, and is consumed on successful verification. A new code replaces the previous code for the same account.
