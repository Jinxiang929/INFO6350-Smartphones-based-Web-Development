# OneConnect Live Demo Script

Keep this page beside the emulator. Read from **Say** while following **Do and show**. Use the startup commands and setup checklist in the [Demo Guide](DEMO_GUIDE.md#2-open-three-terminals).

Open the emulator on the sign-in screen. Have the **Bookings** and **SandboxSms** sheets, the demo inbox, and a second phone ready. Write down the actual booking numbers as you go. In this script, **Booking 1** is the one you pay for, **Booking 2** is the one you cancel, and **Booking 3** reuses the canceled slot.

## 1. Connection detection

| Do and show | Say |
| --- | --- |
| Switch from the last slide to the emulator. Point to the green **Connected** indicator on the sign-in screen. | “Here’s OneConnect running on Android. This green dot tells me the app can reach Flask.” |
| In Terminal 1, press **Ctrl+C**. Switch back to the app and wait for **Not connected**. | “I’ll stop the server for a moment. The phone is still online, but the app can’t reach the backend. You can see the status change here.” |
| Restart Flask with the command below. Return to the emulator and point to **Connected** when it turns green. | “Flask is back up. The app checks again and picks up the connection on its own. Now I can sign in.” |

```bash
python -m flask --app app run --host 0.0.0.0 --port 5002
```

## 2. Email sign-in, MFA, resend, and Google sign-in

| Do and show | Say |
| --- | --- |
| Enter the prepared email and password. Tap **Sign in**. Show **Verify your email** and the resend countdown. | “I’ll start with email and password. After that first check, OneConnect sends a six-digit code to my email. The app gives me access to bookings and messages after I verify that code.” |
| When the countdown ends, tap **Resend code**. Open the inbox privately, enter the latest code, and tap **Verify**. Point to **Explore**, **Messages**, and **Help** once the app opens. | “If the email is delayed, I can request another one here. Once the new code arrives, I use that one. Now I’m signed in, and these are the three main tabs.” |
| Tap **Log out**, then **Sign in with Google**. Choose the demo Google account. Complete its email verification and stay signed in as this account for the rest of the demo. | “Now I’ll try Google sign-in. It takes me to the same email verification screen. Once that code is verified, Flask issues the JWT the app uses for signed-in requests.” |

If both sign-in methods use the same email, wait out any remaining 30-second cooldown after the resend before starting Google sign-in.

## 3. Nearby stores

| Do and show | Say |
| --- | --- |
| Tap **Explore**. If prompted, tap **Allow location** and choose **While using the app**. Point to **Location enabled** when it appears. | “Explore can show me the demo store directory right away. With location enabled, the app can also show how far away each store is.” |
| In the emulator, open **Extended controls → Location**. Set Palo Alto at `37.4443, -122.1400`. Come back to **Explore** and point to Palo Alto Demo Studio and the distances below it. If you show a second position, set Sunnyvale at `37.3688, -122.0363`, show the order change, then return to your planned store. | “I’ve set the emulator near Palo Alto. Flask sorts the nearby stores by distance, so the closest one comes first. I’ll come back here to book a time after showing the Help tab.” |

## 4. AI help, voice, and translation

| Do and show | Say |
| --- | --- |
| Tap **Help**. Type `What services can I book?` and tap the send arrow. When the reply appears, point to it, then tap the triangle **Play reply** button. Let the audience hear a few seconds. | “I’ll ask what I can book. Here’s the assistant’s reply. I can read it, or tap play and listen.” |
| Type `Can I book a fitting appointment?` in the composer. Tap **Translate draft → Spanish**. Show **Original** and the editable **Translation** field, then tap **Send translation**. | “I can also write in English and send the question in Spanish. Here’s the original and the translation. I can change the wording before I send it.” |
| After the reply arrives, tap **Languages**. Set **My language** to **English** for a Spanish reply, point to the **Auto-translate** switch, then tap **Done**. Tap **Translate** below the reply and show both versions. If the assistant already replied in English, choose **Spanish** and translate that reply instead. | “Translation works in the other direction too. The original reply stays on screen, and I can read the translation underneath. I can turn on automatic translation here as well.” |
| Tap the microphone. Allow microphone access if Android asks. Say `I want to make an appointment`, then tap the square **Stop and transcribe** button. Point to the text in the composer and edit a word if needed. | “Now I’ll say the next request out loud. The transcript lands in the message box, so I can fix it before sending.” |
| Keep the transcript in the composer. Tap **Use as SMS**, enter `+12025550102`, then tap **Open Messages**. Show the prefilled draft in the device's messaging app. Use Android **Back** to return to OneConnect. Leave the device draft unsent. | “I can use that same transcript as a text message. This opens the phone’s messaging app with the draft already filled in. I’ll come back to OneConnect to show our sandbox messages separately.” |
| In **Help**, send `I want to make an appointment`. Tap **Book an Appointment** on the reply. Show the booking form, then tap **Back** before submitting. Return to **Help**, send `Show my appointments`, then tap **View My Appointments**. Show the list and tap **Back**. | “The assistant can take me straight to the booking form. It can also open My Appointments. I still choose and confirm the time myself.” |

## 5. Sandbox SMS and the AI reply

| Do and show | Say |
| --- | --- |
| Tap **Messages → Line A**. Send `Hi, I would like a fitting appointment. What should I provide?` Switch to **Line B**. Point to the same message under **Received** and show the **From** and **To** numbers. | “These are two simulated phone lines. I send the question from Line A, then switch to Line B to see what the store receives.” |
| Show Terminal 2 when `SMS agent replied to message ...` appears. Switch to **Line A** and point to the received **AI reply**. | “That customer message also starts an AI reply from Line B. Back on Line A, I can see the reply in the same conversation.” |
| Switch to **Line B** and send `Thanks, we can help with that.` Switch back to **Line A** and show the manual reply. Open the **SandboxSms** sheet and show the new `manual` and `ai_reply` rows. Point to the AI row's `reply_to_message_id`. | “The store can send a manual reply too. In Sheets, the AI reply points back to the ID of the original message. A separate worker copies these records over, so the sheet can update a little after the app.” |

## 6. Book, pay, and scan the QR code

| Do and show | Say |
| --- | --- |
| Tap **Explore**, choose the prepared store, and tap **Book appointment**. Tap **Enable booking notifications** and **Allow** if prompted. Choose the service, date, and first planned time. Tap **Confirm booking**. | “Let’s make a booking. I’ll pick the service and time, then confirm. I’ve enabled notifications so you can see what happens when the booking goes through.” |
| On **Booking confirmed**, point to the booking number and **Unpaid** badge. Record it as **Booking 1**. Pull down the Android notification shade and show the booking confirmation. Close the shade, then open **Messages → Line A** and show the booking SMS. | “The appointment already has a booking number, even though it’s unpaid. The confirmation appears in the Android notification shade and as a sandbox text on Line A.” |
| Open the **Bookings** sheet. Find that booking number. Point to the store, service, date, time, signed-in email, and `confirmed` status. | “The same appointment is here in Sheets, with the customer email and the appointment details. I’ll use this booking number to check the payment update in a minute.” |
| Return to **Explore → My Appointments**. If Explore returns you to the confirmation screen first, tap **Back** there. Find **Booking 1** and tap **Pay with Stripe**. Show PaymentSheet. Enter `4242 4242 4242 4242`, a future expiry date, any three-digit CVC, and `12345` if a ZIP is required. Submit the payment. | “I can leave the confirmation screen and pay later from My Appointments. This is Stripe’s native PaymentSheet. I’m using a sandbox test card for the same booking.” |
| Back in **My Appointments**, wait for **Paid**. If it still shows **Processing**, tap **Refresh** when available. If the QR dialog opens automatically, point to it. Otherwise tap **Show QR code**. | “Flask checks the payment with Stripe. Once it confirms the payment, the same booking shows Paid and the QR code becomes available.” |
| Open **Camera** on the second phone, scan the emulator's QR code, and tap the detected link. Show the service, date, and time on the phone. | “I can scan this with a second phone. The link opens the appointment details for the booking I just paid for.” |
| Tap **Done** on the QR dialog. Pull down the emulator's notification shade and show the payment alert. Open **Messages → Line A** to show the payment SMS. In Sheets, show `paid` on the original **Bookings** row and `payment_confirmation` in **SandboxSms**. | “The payment generates its own Android notification and sandbox text. In Sheets, the original booking row now says Paid, and the payment text has its own message row.” |

## 7. Cancel an unpaid booking and reuse its slot

| Do and show | Say |
| --- | --- |
| Go to **Explore**. Tap **Back** first if Explore still shows My Appointments. Choose the same store and book your second prepared slot. Record the new number as **Booking 2** and leave it unpaid. | “I’ll make a second booking so I can show what happens when a customer cancels before paying.” |
| Tap **Back → My Appointments**. Find **Booking 2**, tap **Cancel appointment**, and tap **Cancel appointment** again in the confirmation dialog. Show **Canceled** in the app and `canceled` on its **Bookings** row. If the card shows a pending Sheets update, tap **Retry Sheets sync**. | “The original booking stays in the list, and its sheet row now says Canceled. That time is available again.” |
| Tap **Back** to return to Explore. Open the same store and book the exact date and time from **Booking 2**. Point to the new booking number and record it as **Booking 3**. | “I’ll use the same store and time again. It goes through, and I get a new booking number.” |

## 8. Show the records and log out

| Do and show | Say |
| --- | --- |
| In **Bookings**, point to the paid booking and the canceled booking. Switch to **SandboxSms** and match a confirmation to the **Booking #** in the SMS body. | “Here are the records from the demo. The booking tab shows what happened to each appointment. The messages tab keeps the conversation history, and I can match a text to the booking number in its body.” |
| Return to the app and tap **Log out**. Show the sign-in screen. If Terminal 1 is visible, point to `POST /api/auth/logout` returning `204`. | “I’ll log out to close the session. The app goes back to sign-in, and Flask revokes the access token. That’s the customer flow, from finding a nearby store to paying for an appointment and opening its QR code. Thanks. I’m happy to take questions.” |
