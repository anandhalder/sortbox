# SMS permissions declaration (Play Console)

**Core functionality**: Default SMS handler.

**Why Sortbox needs SMS and MMS access**

Sortbox is a full replacement for the phone's messaging app. When the user sets it as the
default SMS app, Android requires it to receive, store, show and send all SMS and MMS. Every
feature runs on the device and needs the message text:

- reading and replying to conversations, group texts and pictures (MMS)
- sorting messages into Personal, Transactions, Promotions and OTP tabs
- one-time code detection with a Copy button
- bill, trip, delivery and AutoPay reminders read from the user's own texts
- spam and scam warnings, blocking, and reporting
- the user's scheduled messages

Sortbox asks the user to make it the default SMS app on first launch, and only works as the
default. It has **no internet permission**, so message content cannot leave the device, except
in a backup file the user explicitly saves.

**Permissions**: READ_SMS, SEND_SMS, RECEIVE_SMS, RECEIVE_MMS, RECEIVE_WAP_PUSH.

**Exact alarms (SCHEDULE_EXACT_ALARM)**: used only to send messages at the time the user
schedules them (long-press Send). Nothing else uses exact alarms.

**Demo video (record on a real phone, about 60 seconds)**
1. Fresh install, then the prompt to set Sortbox as the default SMS app is accepted.
2. Receive a text, open it, reply.
3. Show tabs sorting an OTP, a bank text and a promotion.
4. Long-press Send and schedule a message.
