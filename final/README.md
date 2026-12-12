# OneConnect

OneConnect is an INFO 6350 final project for local service discovery, customer support, and appointment booking. The Android app lets a customer sign in, browse nearby demo stores, ask for help, book and pay for a service, and open a QR code that shows the appointment details on a second device.

[Demo Guide](DEMO_GUIDE.md) contains the terminal commands, the live presentation sequence, and an English talk track.

## 1. Product flows

| App area | What the customer can do |
| --- | --- |
| Sign in | Sign in with email and password or Google. Complete the same Mailgun email code challenge from either path. Use **Resend code** if the email is delayed. |
| Explore | Browse the demo store directory, grant location access to sort by distance, select a store, and open **My Appointments**. |
| Booking | Select a service, date, and time in the store's Pacific time zone. Confirm the booking, optionally pay immediately, and view the QR code after Stripe confirms payment. |
| My Appointments | Reopen existing appointments, pay for an unpaid appointment using its original booking number, show a paid appointment's QR code, or cancel an eligible unpaid appointment. |
| Messages | Switch between two simulated phone lines, send a sandbox SMS, and see manual replies, AI replies, and booking or payment confirmation messages. |
| Help | Ask the AI assistant, dictate an editable draft, play a spoken AI reply, preview an outgoing translation, and translate an incoming reply while retaining its original text. Booking-related replies can show shortcuts to the existing booking form or appointment list. |
| App header | See whether Android can reach Flask, retry the connection, and log out. |

The stores, services, and phone lines are sample data. Stripe uses Sandbox cards. The QR preview displays the paid appointment's service, date, and time.

## 2. System architecture

```mermaid
flowchart LR
    subgraph Device["Android app"]
        UI["Jetpack Compose screens"]
        VM["ViewModels and StateFlow"]
        Repo["Repositories and Retrofit"]
        Phone["Location, microphone, audio playback, notifications"]
        UI --> VM --> Repo
        VM --> Phone
    end

    subgraph Host["Development machine"]
        API["Flask blueprints"]
        DB[("SQLite")]
        Agent["SMS agent worker"]
        Sync["SMS-to-Sheets worker"]
        API <--> DB
        DB <--> Agent
        DB <--> Sync
    end

    Repo -->|"HTTP over ADB reverse and bearer JWT"| API
    UI -->|"Google Credential Manager"| Google["Google identity"]
    API -->|"Verify Google ID token"| Google
    API -->|"Email OTP"| Mailgun["Mailgun Sandbox"]
    API -->|"Chat, translation, STT, and TTS"| OpenAI["OpenAI"]
    Agent -->|"Generate a Line B reply"| OpenAI
    API <-->|"Create and verify PaymentIntent"| Stripe["Stripe Sandbox"]
    UI -->|"Native PaymentSheet"| Stripe
    API -->|"Write booking and payment status"| Sheets["Google Sheets"]
    Sync -->|"Write SMS records"| Sheets
    Camera["Second phone camera"] -->|"Open signed appointment preview"| API
```

### Android MVVM

The app source is under [android/app/src/main/java/com/example/oneconnect](android/app/src/main/java/com/example/oneconnect).

| Layer | Responsibility |
| --- | --- |
| `MainActivity.kt` and `ui/` | Compose navigation, form and chat rendering, Stripe PaymentSheet, permission prompts, and display of loaded QR images. The three signed-in tabs are **Explore**, **Messages**, and **Help**. |
| `viewmodel/` | Screen state in `StateFlow`, asynchronous operations, input validation, loading and error states, and coordinating the repositories. |
| `repository/` and `network/` | Map app operations to Retrofit calls and attach the appropriate bearer token. The speech client has a longer timeout for audio uploads and synthesis. |
| `model/` | Request and response DTOs, store and appointment records, SMS rows, and chat messages with optional navigation actions. |
| `location/`, `audio/`, and `notification/` | Connect the Android location provider, record and play audio, and post local booking and payment notifications. |

### Flask and data ownership

[backend/app.py](backend/app.py) loads `backend/.env` and registers feature blueprints. The API and both background workers use `backend/instance/oneconnect.sqlite3`. SQLite is the operational store for authentication, bookings, payments, message history, jobs, and synchronization checkpoints. Google Sheets is the prototype's reporting and inspection layer.

| Storage area | Data and behavior |
| --- | --- |
| SQLite authentication | Password hashes, Google sign-in nonces, email verification challenges, and revoked access tokens. |
| SQLite bookings and payments | Customer email, store, service, appointment slot, payment identifiers, cancellation details, and Sheets synchronization markers. |
| SQLite SMS and jobs | Account-scoped manual messages, automated replies, booking and payment messages, worker jobs, and each spreadsheet's last synchronized message ID. |
| Google Sheets `Bookings` | One row per booking with `booking_id`, store, service, date, time, time zone, current status, UTC creation time, and `customer_email`. The status progresses through `confirmed`, `paid`, or `canceled`. |
| Google Sheets `SandboxSms` | Message ID, sender, recipient, body, UTC send time, message type, and optional reply-to message ID. The worker writes each message to row `message_id + 1` and advances its checkpoint after Sheets accepts the write. |

The signed-in list and message API filter records by the JWT account. The spreadsheet is a shared administrative view, so use a restricted test sheet. Match a booking notification to `Bookings.booking_id` using the **Booking #** in the message body. `SandboxSms.message_id` identifies the message itself.

## 3. How the key workflows run

### Sign-in and session lifecycle

```mermaid
sequenceDiagram
    participant App as Android app
    participant API as Flask auth
    participant Google as Google identity
    participant Mail as Mailgun Sandbox

    alt Email and password
        App->>API: Submit email and password
        API->>API: Verify password hash
    else Google sign-in
        App->>API: Request one-time nonce
        App->>Google: Request Google ID token with nonce
        Google-->>App: Google ID token
        App->>API: Submit Google ID token
        API->>Google: Verify token and matching nonce
    end
    API->>Mail: Send six-digit email code
    API-->>App: Challenge ID and scoped resend JWT
    opt Email is delayed
        App->>API: Request another code with resend JWT
        API->>Mail: Send replacement code
    end
    App->>API: Submit challenge ID and latest code
    API-->>App: OneConnect access JWT
    App->>API: Use access JWT on protected routes
    App->>API: Log out
    API->>API: Record the revoked token
    API-->>App: 204 No Content
```

A new email code normally has a five-minute lifetime within a ten-minute verification session. The server allows up to three resends per challenge with a 30-second cooldown and keeps the existing failed-attempt count. A successful replacement invalidates the previous code. The separate resend JWT can authorize another email but cannot access signed-in routes. The access JWT is issued after MFA, lasts one hour, and becomes unusable after server-confirmed logout. Android also clears the local session and requests Credential Manager cleanup.

### Discover, book, pay, and view the QR code

1. Android requests location in **Explore**. With permission, it sends the latest coordinates to Flask. Flask filters and sorts the demo stores within 25 km. The directory remains available as a fallback.
2. The selected store opens its booking form. Demo services are **Consultation** and **Fitting Appointment**. The API offers the next seven dates with candidate slots at 10:00, 11:00, 14:00, and 15:00 in `America/Los_Angeles`. Flask checks slot availability when the customer submits.
3. Flask reserves a slot in SQLite and writes the booking to `Bookings` before returning confirmation. The active-slot constraint is on store, date, and time. If the Sheets write fails, retry the same selection to finish the existing reservation.
4. Android can start a native Stripe PaymentSheet from the confirmation page or from **My Appointments**. Flask creates the PaymentIntent using the configured Sandbox account and the current USD 10.00 demo amount.
5. A PaymentSheet result triggers server verification. Flask checks Stripe through the payment-status endpoint and can also process a signed Stripe webhook. Verified payment updates the existing booking row and creates a payment confirmation message. Repeated checks reuse the same booking and confirmation record.
6. A paid appointment's owner can fetch a QR PNG. Android displays it on the confirmation screen or in **My Appointments**. The QR contains a signed preview link valid for one hour. A phone camera can open the link and display the appointment information if it can reach the Flask host.
7. An eligible unpaid booking can be canceled by its owner. Flask checks outstanding Stripe payment state before releasing the slot. It retains the original booking record as canceled and updates the same row in `Bookings`. Android offers **Retry Sheets sync** when the local cancellation is saved and Sheets synchronization is pending.

Booking and payment notifications appear in two places. Android posts local notifications for confirmed events when permission is granted. Flask records separate simulated Line B-to-Line A SMS notifications that appear in **Messages** and are exported to `SandboxSms` by the worker.

### Help, speech, translation, and the SMS agent

- Text chat uses the OpenAI Responses API. A structured reply can include a booking shortcut or a shortcut to **My Appointments**. Android opens those screens while the customer remains responsible for submitting forms and payments.
- Android records an audio clip and uploads it to Flask for OpenAI transcription. The returned text fills the composer. **Use as SMS** opens an editable draft in the device's messaging app. The **Messages** tab uses OneConnect's separate simulated gateway.
- The play button requests AI-generated audio from Flask and plays it in the app. Outgoing translation is previewed before sending. A translated incoming reply is displayed alongside the original. **Languages** also contains the auto-translation setting.
- A manual sandbox SMS from Line A to Line B creates one queued job. The SMS worker calls OpenAI and writes one reply from Line B to Line A. Line B replies and system notification messages do not create further jobs. Request IDs, job claims, and reply IDs protect against duplicate messages and reply loops.
- The Sheets worker runs separately from the Flask API and the SMS agent. Android can show a message from SQLite immediately while `SandboxSms` waits for the next successful batch.

| Sandbox line | Number | Typical use |
| --- | --- | --- |
| Line A | `+12025550101` | Customer side and recipient of confirmations |
| Line B | `+12025550102` | Store side and source of AI replies and confirmations |

## 4. Setup

### Requirements

- Python 3.13 and a virtual environment at `final/.venv`.
- Android Studio with the bundled Gradle JDK, Android SDK Platform 37, Platform Tools, and an Android emulator with Google Play services for Google sign-in. The app's minimum SDK is 26. The project's Gradle wrapper is included.
- A Mailgun Sandbox domain with the demo recipient verified, a Google OAuth configuration, an OpenAI API key, a Google Sheet shared with its service account, and Stripe Sandbox test keys.
- A second phone on the same reachable network as the development machine if you want to scan the QR with its Camera app.

Use the commands from the `final` project directory. Create the local environment once, or activate it if it already exists.

```bash
cd /path/to/INFO6350/final
python3.13 -m venv .venv
source .venv/bin/activate
python -m pip install -r backend/requirements.txt
```

### Flask configuration

Create or update `backend/.env` with your own test values. The following block documents the supported keys and contains placeholders.

```dotenv
ONECONNECT_SECRET_KEY=replace_with_a_private_random_value
GOOGLE_WEB_CLIENT_ID=replace_with_your_web_client_id.apps.googleusercontent.com

MAILGUN_DOMAIN=replace_with_your_sandbox_domain
MAILGUN_API_KEY=replace_with_your_mailgun_key
MAILGUN_REGION=US

OPENAI_API_KEY=replace_with_your_openai_key
OPENAI_MODEL=gpt-4.1-mini

SMS_SHEETS_SPREADSHEET_ID=replace_with_your_spreadsheet_id
SMS_SHEETS_CREDENTIALS=/absolute/path/to/service-account.json

STRIPE_SECRET_KEY=sk_test_REPLACE_ME
STRIPE_WEBHOOK_SECRET=

BOOKING_QR_PUBLIC_BASE_URL=http://your-mac-lan-ip:5002
```

| Area | Setup detail |
| --- | --- |
| Flask secret | Generate a private value once with `python -c 'import secrets; print(secrets.token_hex(32))'` and keep it stable between restarts. It protects JWTs, verification codes, and signed QR previews. |
| Google OAuth | Set the backend ID to the **Web application** client ID. Set up an Android OAuth client for `com.example.oneconnect` and the SHA-1 of the signing key used by your build. Run `./gradlew signingReport` from `android/` to find the configured SHA-1. [Android Credential Manager guide](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation) |
| Mailgun | Use the domain's actual region and verify the recipient address for that sandbox. Use a verified Google account email when demonstrating Google sign-in. [Mailgun authorized recipients](https://help.mailgun.com/hc/en-us/articles/217531258-Authorized-Recipients) |
| Google Sheets | Enable the Sheets API, configure a service account, and share the sheet with its email as an **Editor**. Create tabs named exactly `Bookings` and `SandboxSms`. The app writes their headers. [Google Sheets values batch update](https://developers.google.com/workspace/sheets/api/reference/rest/v4/spreadsheets.values/batchUpdate) |
| Stripe | Use a test secret key on Flask and the matching test publishable key in [stripe_config.xml](android/app/src/main/res/values/stripe_config.xml). Set the XML string named `stripe_publishable_key` to your `pk_test_...` value. The webhook signing secret comes from a listener or configured endpoint when webhook delivery is part of the setup. [Stripe testing](https://docs.stripe.com/testing) |
| QR preview | Set the base URL to the laptop's LAN address for a physical phone. For example, macOS often reports its Wi-Fi IP through `ipconfig getifaddr en0`. Test the URL from the phone before presenting. |

Keep `.env`, the service-account JSON, and the SQLite data private. Only the Stripe **publishable** key belongs in Android resources. On a new database, create an email-password demo account with a verified recipient address.

```bash
cd backend
python -m flask --app app create-user --email demo@example.com
```

The command prompts for a password of 12 to 128 characters. Replace the example email with a recipient you control. Google sign-in uses a verified Google identity and its email challenge.

## 5. Run locally

Launch one emulator in Android Studio. The committed debug app uses `http://127.0.0.1:5002/` in Retrofit. Reverse port 5002 so that the emulator's loopback reaches the Flask server on the host. The debug manifest permits HTTP for this loopback address.

```bash
adb devices
adb reverse tcp:5002 tcp:5002
adb reverse --list
```

On macOS with the default SDK path, use `"$HOME/Library/Android/sdk/platform-tools/adb"` in place of `adb` if it is missing from the shell's PATH. For multiple attached devices, use `adb -s SERIAL reverse tcp:5002 tcp:5002` with the emulator serial from `adb devices`.

Open three terminal tabs. Use this directory and environment in each tab before starting its process.

```bash
cd /path/to/INFO6350/final/backend
source ../.venv/bin/activate
```

| Terminal | Command | Role |
| --- | --- | --- |
| 1. Flask | `python -m flask --app app run --host 0.0.0.0 --port 5002` | API logs, Android requests, and the LAN QR preview. |
| 2. SMS agent | `python -m flask --app app sms-agent` | Processes queued Line A-to-Line B messages and writes Line B replies. |
| 3. Sheets worker | `python -m flask --app app sms-sheets-sync --watch` | Exports new SMS rows while the terminal is open. Omit `--watch` for a one-time catch-up. |

Start Flask first and verify its public health endpoint from a free shell before starting the other workers.

```bash
curl -fsS http://127.0.0.1:5002/api/health
```

The JSON contains `"service":"OneConnect"` and `"status":"ok"`. Open [android/](android/) in Android Studio, select the debug app and the emulator, and click **Run**. A command-line debug build uses `./gradlew :app:assembleDebug` from `android/`.

### Optional Stripe webhook terminal

The normal demonstration can verify a real Sandbox PaymentIntent when Android calls **Refresh payment**. A fourth terminal is useful for showing Stripe webhook delivery in addition to that path.

```bash
stripe login
stripe listen --events payment_intent.succeeded,checkout.session.completed \
  --forward-to http://127.0.0.1:5002/stripe/webhook
```

Use the same Stripe test environment as the app. For a new listener, copy its signing secret into `STRIPE_WEBHOOK_SECRET` in `backend/.env` privately and restart Flask to load it. Keep the listener running. The native Android checkout produces `payment_intent.succeeded`. [Stripe CLI listen](https://docs.stripe.com/cli/listen)

## 6. API reference

| Method and path | Authorization | Purpose |
| --- | --- | --- |
| `GET /api/health` | Public | Check Flask connectivity. |
| `POST /api/auth/login` | Email and password | Start an email verification challenge. |
| `POST /api/auth/google/nonce` and `POST /api/auth/google` | Nonce and Google ID token flow | Verify Google identity and start MFA. |
| `POST /api/auth/resend-otp` | Resend JWT | Send a replacement verification code. |
| `POST /api/auth/verify-otp` | Challenge ID and email code | Verify MFA and issue an access token. |
| `GET /api/auth/me` and `POST /api/auth/logout` | Access JWT | Read profile or revoke the current session. |
| `GET /api/stores` and `POST /api/stores/nearby` | Access JWT | Read the directory or find stores near device coordinates. |
| `POST /api/chat` and `POST /api/translate` | Access JWT | Ask the assistant or translate text. |
| `POST /api/speech/transcribe` and `POST /api/speech/synthesize` | Access JWT | Upload audio for transcription or generate reply audio. |
| `GET /api/sms/messages` and `POST /api/sms/messages` | Access JWT | List or send account-scoped sandbox SMS records. |
| `GET /api/bookings/options` | Access JWT | Read options for a store. |
| `GET /api/bookings` and `POST /api/bookings` | Access JWT | List the customer's bookings or reserve a new slot. |
| `POST /api/bookings/{id}/payment-intent` and `POST /api/bookings/{id}/payment-status` | Access JWT | Start or verify a payment for the original booking ID. |
| `POST /api/bookings/{id}/cancel` and `GET /api/bookings/{id}/qr` | Access JWT | Cancel an eligible unpaid booking or load a paid booking's QR PNG. |
| `POST /stripe/webhook` | Stripe signature | Process verified payment events. |
| `GET /booking-preview/{token}` | Signed, expiring preview token | Display the details of the paid appointment for a scan. |
| `GET /checkout/return` | Public | Show the return page for the legacy browser checkout flow. |

## 7. Troubleshooting

| Symptom | Check |
| --- | --- |
| **Not connected** | Run the health check on the Mac. Confirm the emulator has network access and `adb reverse --list` includes port 5002. The app checks both device connectivity and Flask health. |
| The code does not arrive | Confirm the address is verified in Mailgun Sandbox, check spam and Mailgun logs, and use **Resend code** after the cooldown. |
| SMS appears in Android but the spreadsheet lags | Check Terminal 3 and the `SandboxSms` tab. Run one catch-up sync or keep the worker running with `--watch`. Compare message IDs when checking the synchronization checkpoint. |
| SMS sends but there is no AI reply | Use **Line A** to send to Line B, check Terminal 2, and verify the OpenAI key and quota. |
| Booking confirmation returns a Sheets error | Confirm the spreadsheet ID, both tab names, and Editor access for the service account. Retry the same service and slot so Flask can complete the existing reservation. |
| PaymentSheet opens with an error | Check that the Android publishable key and Flask secret key belong to the same Stripe Sandbox. Check Terminal 1 for the returned HTTP status. |
| Payment succeeds but the app still shows unpaid | Tap **Refresh payment**, or **Refresh** in **My Appointments** while verification is pending. The server must see success before it marks the booking as paid and enables the QR code. |
| QR scans but the preview fails to load | Open `http://your-mac-lan-ip:5002/api/health` from the scanning phone. Ensure the QR base URL matches the Mac's LAN address and the phone can reach it. Refresh an expired QR code. |
| The store cards have no distance | Enable device location and grant OneConnect access. In the emulator, use **Extended controls → Location** to set a position near a demo store. [Android Emulator location controls](https://developer.android.com/studio/run/emulator-extended-controls) |
