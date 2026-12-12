# OneConnect Live Demo Guide

**Run time** 12 to 15 minutes after setup

**What to have on screen** Android Studio with the emulator, the `Bookings` and `SandboxSms` tabs in one Google Sheet, and the terminal tabs below. Keep the Mailgun-authorized inbox available for codes and a second phone ready for the QR scan.

[Architecture README](README.md) covers configuration, data flow, and API routes.

## 1. Before presenting

- [ ] Use an AVD with Google Play services and start it before running `adb reverse`.
- [ ] Confirm one Mailgun-verified email can receive codes. For the two sign-in demonstrations, prepare an email-password account and a working Google account with a verified sandbox recipient address.
- [ ] Rehearse the emulator microphone. Enable host microphone input in the emulator controls if required and grant the app microphone access when prompted.
- [ ] Turn on emulator location and prepare the demo coordinates `37.4443, -122.1400` for Palo Alto and `37.3688, -122.0363` for Sunnyvale.
- [ ] Select two distinct unoccupied slots in the current seven-day date window. Leave them open for the demo. The first will be paid and scanned. The second will be canceled and booked again.
- [ ] Verify the emulator and Flask are set to the same Stripe Sandbox. Have the Stripe test card `4242 4242 4242 4242` ready. Use any future expiration date and a three-digit CVC. Use a test ZIP such as `12345` if prompted. [Stripe test cards](https://docs.stripe.com/testing#cards)
- [ ] Check the real phone can open `http://<mac-lan-ip>:5002/api/health` on the local network. Confirm `BOOKING_QR_PUBLIC_BASE_URL` points to that same address.
- [ ] Prepare a demo inbox and sheet view that you can share without exposing passwords, verification codes, API keys, or unrelated account information.

## 2. Open three terminals

Use three tabs in one terminal window. Open a fourth tab only if you intend to show Stripe webhook delivery. A normal PaymentSheet demo uses the app's payment-status verification with the three tabs below.

These commands use the project location on the demo Mac. Adjust the `cd` path if you move the project.

### Terminal 1 — Flask and ADB forwarding

Start the emulator first, then run:

```bash
cd /Users/jinxiang/Desktop/for_study/INFO6350/final/backend
source ../.venv/bin/activate
export PATH="$HOME/Library/Android/sdk/platform-tools:$PATH"
adb devices
adb reverse tcp:5002 tcp:5002
adb reverse --list
python -m flask --app app run --host 0.0.0.0 --port 5002
```

Look for the Flask server on port 5002. Keep this tab open for request logs. If `adb devices` lists multiple targets, use `adb -s SERIAL reverse tcp:5002 tcp:5002` with the emulator's serial.

### Terminal 2 — SMS AI agent

```bash
cd /Users/jinxiang/Desktop/for_study/INFO6350/final/backend
source ../.venv/bin/activate
curl -fsS http://127.0.0.1:5002/api/health
python -m flask --app app sms-agent
```

The health JSON should contain `"service":"OneConnect"` and `"status":"ok"`. The worker should report `SMS agent is listening for Sandbox Line B jobs.`

### Terminal 3 — Google Sheets SMS sync

```bash
cd /Users/jinxiang/Desktop/for_study/INFO6350/final/backend
source ../.venv/bin/activate
python -m flask --app app sms-sheets-sync --watch
```

Look for `Watching for Sandbox SMS messages.` When new rows are written, the worker prints a `Synced ... Sandbox SMS message(s).` line. Booking rows are written by Flask, so this worker's log is specifically for `SandboxSms`.

### Optional Terminal 4 — Stripe webhook listener

Set this up before sharing the screen. Use the test environment that matches the Android and Flask keys. If a new listener prints a signing secret, put it in `backend/.env` as `STRIPE_WEBHOOK_SECRET` privately and restart Terminal 1 to load it.

```bash
stripe login
stripe listen --events payment_intent.succeeded,checkout.session.completed \
  --forward-to http://127.0.0.1:5002/stripe/webhook
```

Keep the listener open. During native payment, look for delivery of `payment_intent.succeeded` and Flask's successful response. [Stripe CLI listen](https://docs.stripe.com/cli/listen)

Once the terminals are ready, open `final/android` in Android Studio and click **Run** on the emulator. Start the presentation at the sign-in screen.

## 3. Present in this order

Use **Booking 1**, **Booking 2**, and **Booking 3** as speaking notes. Write down the actual app-generated booking numbers as they appear.

### 1. Open the app and show connection detection — about 1 minute

**Do**

1. Show the green dot and **Connected** on the sign-in screen.
2. In Terminal 1 press **Ctrl+C**. Return to the emulator and wait for **Not connected**.
3. Restart Flask in the same terminal:

   ```bash
   python -m flask --app app run --host 0.0.0.0 --port 5002
   ```

4. Show **Connected** again. If time permits, toggle airplane mode or Wi-Fi in the emulator briefly while Flask stays running, then restore networking before signing in.

**Say**

> OneConnect is an Android app for local services. The indicator reflects both the device network and the Flask health endpoint. I can show the backend going away and the app recovering.

**Show as proof** Green to red to green, plus the health requests in Terminal 1.

### 2. Show email sign-in, resend, and Google sign-in — about 2½ minutes

**Do**

1. Sign in with the prepared local email and password. Stop at **Verify your email**.
2. While the countdown runs, explain the two-stage sign-in. After 30 seconds, click **Resend code** and enter the newest code privately.
3. Show that the three-tab app is now available. Tap **Log out**.
4. Select **Sign in with Google**. Choose the prepared account and complete its email code. Keep this session for the rest of the presentation.

**Say**

> Email-password and Google sign-in both lead to the same email verification step. Resend uses a restricted token, and a successful resend replaces the previous code. Only after MFA succeeds does the app receive the access JWT for bookings, messages, and AI requests.

**Show as proof** Terminal 1 contains the login, resend, verification, and Google routes. The signed-in tabs appear after the correct code.

### 3. Show nearby stores and the location permission — about 1 minute

**Do**

1. Open **Explore**. Tap **Allow location** if the app requests it. Choose the while-in-use permission.
2. In the emulator, open **Extended controls → Location**. Set Palo Alto at `37.4443, -122.1400`, return to Explore, and wait for **Location enabled** and the distance ordering.
3. If you want to show live movement, set Sunnyvale at `37.3688, -122.0363`, show the closest card changing, then return to Palo Alto if it is the store you prepared.
4. Point out **My Appointments**. Leave the two planned appointment slots free for the later steps.

**Say**

> Explore can display the demo store directory immediately. With location permission, Android reports coordinates to Flask, which sorts stores by distance and returns nearby results.

**Show as proof** Location badge and distance values. Location permission may already be granted from rehearsal. [Android Emulator location controls](https://developer.android.com/studio/run/emulator-extended-controls)

### 4. Show AI chat, speech, translation, and shortcuts — about 2½ minutes

**Do**

1. Open **Help**. Send `What services can I book?` and play the AI response with the triangle icon.
2. Type `Can I book a fitting appointment?` as a draft. Tap **Translate draft**, choose **Spanish**, and show the original and editable translation preview. Confirm the translation if you want to send it.
3. Open **Languages**, set **My language** to **English**, and use **Translate** on an AI reply. Point to the original text and translated text. Briefly show the **Auto-translate** setting.
4. Tap the microphone, say `I want to make an appointment`, then tap the stop icon. Show the transcript in the message field and edit it if needed.
5. With the transcript still in the composer, tap **Use as SMS**. Use the sandbox number `+12025550102` as the sample recipient and tap **Open Messages**. Show the prefilled device draft and return to OneConnect without sending it.
6. Send `I want to make an appointment` in Help. Tap **Book an Appointment**, show the form, and go back before confirming a booking.
7. Return to **Help**, send `Show my appointments`, and tap **View My Appointments**. Show the list and return to Explore.

**Say**

> The assistant can answer, translate, transcribe, and speak replies. Its booking suggestions open normal app screens, where the customer makes the final choice. The editable dictation draft can also be opened in the device's messaging app.

**Show as proof** Play control, editable speech transcript, translation preview and incoming translation, SMS draft, and both assistant shortcuts.

### 5. Show the sandbox SMS gateway and AI agent — about 1 minute

**Do**

1. Go to **Messages**, choose **Line A**, and send `Hi, I would like a fitting appointment. What should I provide?`
2. Switch to **Line B** to show the same message as received. Point out the selected line and the corresponding sender and recipient numbers.
3. Watch Terminal 2 for `SMS agent replied to message ...`. Switch to **Line A** and show the received **AI reply**.
4. For a manual two-way demonstration, switch to **Line B**, send `Thanks, we can help with that.`, and show it received on Line A.
5. Refresh the `SandboxSms` tab and show the `manual` and `ai_reply` rows. The AI row's `reply_to_message_id` should reference the original Line A message.

**Say**

> Lines A and B are simulated phone numbers inside the app. A manual customer message from Line A queues one OpenAI reply from Line B. The gateway stores both records, and a separate worker copies them to Sheets.

**Show as proof** Manual send and receive, one AI reply, Terminal 2 processing, and new Sheet rows.

### 6. Make a booking, pay from My Appointments, and scan the QR — about 3 minutes

**Do**

1. In **Explore**, choose the nearby store you prepared. In the booking screen, enable booking notifications if prompted and allow Android notifications. Select a service and the first available demo slot, then tap **Confirm booking**.
2. Record the generated number as **Booking 1**. Show its **Unpaid** badge, the booking notification in the Android notification shade, and the confirmation SMS on **Messages → Line A**.
3. Show its row in `Bookings` with the store, service, date, time, signed-in email, and status `confirmed`.
4. Return to **Explore → My Appointments** and find the same **Booking 1**. Tap **Pay with Stripe** on that card and use the test card prepared earlier. If payment is still processing, tap **Refresh** on the list to recheck Stripe.
5. Show the **Paid** badge and the QR code. If the QR dialog opens automatically, show it there. Otherwise tap **Show QR code** on the paid card.
6. Scan the QR on the emulator with the second phone's Camera app. Tap the detected link and show the service, date, and time on the phone.
7. Show the payment notification in the Android shade and the payment SMS in **Messages → Line A**. Refresh Sheets and point out `paid` on the original booking row and a separate `payment_confirmation` SMS row.

**Say**

> The reservation has a booking number before payment. I can leave the form, reopen the same booking, and pay through Stripe PaymentSheet. Flask verifies the Sandbox payment, updates the original Sheets row, and enables a signed QR link. The phone scan opens the appointment details.

**Show as proof** Same booking number before and after payment, native PaymentSheet, paid badge, system and SMS notifications, Sheets status, and physical phone scan.

### 7. Cancel an unpaid booking and prove the slot is released — about 1½ minutes

**Do**

1. Book the second prepared slot. Record the new number as **Booking 2** and leave it unpaid.
2. In **My Appointments**, tap **Cancel appointment** on Booking 2 and confirm. Show the **Canceled** badge and the same row marked `canceled` in `Bookings`. If needed, tap **Retry Sheets sync**.
3. Book the same store, date, and time again. Show that it succeeds with a different number, **Booking 3**. Booking 2 remains in the list as canceled.

**Say**

> Cancellation keeps the original record and releases its slot. This new booking uses the same slot and receives a new booking number.

**Show as proof** Original canceled row, newly reusable slot, and different booking numbers.

### 8. Close with storage and logout — about 30 seconds

**Do**

1. Briefly show both spreadsheet tabs together. Use the booking number in the message body to match a confirmation to its booking row.
2. Tap **Log out** in OneConnect. Show the sign-in screen and `POST /api/auth/logout` returning `204` in Terminal 1.

**Say**

> Android reads the current session's data from Flask. SQLite keeps the operational records, and Google Sheets gives us a view of bookings and message history. Logging out clears the app session and revokes its access token.

**Show as proof** The matching booking and SMS rows, the sign-in screen, and the logout `204` in Terminal 1.

## 4. If something stalls during the demo

| Symptom | Fast recovery |
| --- | --- |
| Red connection indicator | Verify Terminal 1 is running. Run `adb reverse tcp:5002 tcp:5002` again if the emulator restarted or the forwarding entry disappeared. |
| Email delay | Check spam, wait out the countdown, and resend. If switching sign-in methods, complete the new verification challenge with its newest code. |
| No microphone input | Check Android microphone permission and the emulator's host-microphone setting. Use a typed prompt to continue the rest of the flow if needed. |
| SMS arrives but there is no AI reply | Ensure the message started on Line A, confirm Terminal 2 is running, and allow a few seconds for OpenAI and the Android polling cycle. |
| Sheets is missing the most recent SMS | Confirm Terminal 3 is still watching. The SQLite-backed message appears first, followed by the next successful sheet batch. |
| The chosen time is already booked | Use the other prepared slot or choose a different date and time. Keep a note of the actual slot if you later cancel it. |
| Payment still shows as processing | Use **Refresh** in My Appointments, or **Refresh payment** on the original confirmation screen. Check the Flask terminal and the test payment in the matching Stripe Sandbox. |
| Phone scans but the page does not load | Open the LAN health URL on the scanning phone. Check the laptop's current IP and QR base URL, then reload the QR. The app can still show the generated QR while you diagnose phone-to-laptop access. |
| The notification banner was missed | Pull down the Android notification shade. Ensure that OneConnect has permission and show the corresponding confirmation SMS in Line A. |

## 5. Final feature checklist

- [ ] Device and Flask connectivity states
- [ ] Email/password, Google sign-in, MFA, and resend
- [ ] Location permission and nearby sorting
- [ ] AI chat, speech-to-text, text-to-speech, outgoing preview, and incoming translation
- [ ] Device SMS draft, sandbox Line A/B, AI SMS reply, and Sheets SMS history
- [ ] Booking confirmation with customer email in Sheets
- [ ] Existing unpaid booking paid from My Appointments
- [ ] Android notification and sandbox SMS for both booking and payment
- [ ] Paid QR displayed in Android and scanned on a second phone
- [ ] Unpaid booking canceled, Sheet row updated, and slot reused
- [ ] Booking and My Appointments assistant shortcuts
- [ ] Logout and return to sign-in
