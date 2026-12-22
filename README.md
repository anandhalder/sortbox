<div align="center">

<img src="docs/icon.svg" width="96" alt="Sortbox icon" />

# Sortbox

**A private, smart SMS inbox for Android.**
Sorts your texts into Personal, Transactions, Promotions and OTP, blocks spam,
reminds you of bills and trips, and never sends your messages anywhere.

[![CI](https://github.com/anandhalder/sortbox/actions/workflows/ci.yml/badge.svg)](https://github.com/anandhalder/sortbox/actions/workflows/ci.yml)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

[Features](#features) · [Screenshots](#screenshots) · [Install](#install) · [Build](#build-from-source) · [Contributing](CONTRIBUTING.md) · [Privacy](PRIVACY.md)

</div>

---

## Why Sortbox

Most of the texts we get are bank alerts, OTPs and offers, and the few that matter get
lost. Sortbox reads each message **on your phone**, puts it in the right tab, and pulls
out what you need: the code to copy, the bill that's due, the train you're catching.

- **No account, no server, no ads.** Messages stay in Android's own SMS store.
- **Works offline.** Sorting, reminders and the money summary are plain on-device rules.
- **Made for Indian SMS formats** (bank, UPI, IRCTC, airline, telecom), and works anywhere.

## Features

| | |
|---|---|
| 🗂️ **Smart inbox** | Personal, Transactions, Promotions and OTP tabs. Long-press to move a sender, and Sortbox remembers. |
| 🔐 **One-tap OTP** | Copy the code straight from the notification or the chat. Optionally delete old codes automatically. |
| 🚫 **Spam blocking** | Block senders or words. Spam lands silently in its own folder, so nothing is lost. |
| 💬 **Full messaging** | Send and receive SMS and MMS, pictures, group chats, delivery reports, reply from the notification, dual SIM. |
| ⏰ **Scheduled messages** | Long-press Send to send later: in an hour, tonight, tomorrow, or any time. |
| ⭐ **Starred messages** | Keep the important ones one tap away. |
| 🧾 **Bill reminders** | Due date and amount read from biller and card texts, with a reminder two days ahead. |
| 🚆 **Trips and bookings** | Train, flight, movie and event cards with PNR, times and a reminder before you leave. |
| 💰 **Money summary** | Account balances plus this month's spending and income, from your bank texts. |
| 🔎 **Search, archive, drafts** | Search every message, archive chats, and unsent text is kept. |
| ☁️ **Backup and restore** | One-off or automatic daily backup to any file, including Google Drive. |
| 🌙 **Dark theme** | System, light or dark, with Material You colours on Android 12+. |

## Screenshots

<p align="center">
  <img src="docs/screenshots/inbox.png" width="200" alt="Sorted inbox" />
  <img src="docs/screenshots/otp.png" width="200" alt="One-time code with copy button" />
  <img src="docs/screenshots/upcoming.png" width="200" alt="Upcoming bills and trips" />
  <img src="docs/screenshots/group-mms.png" width="200" alt="Group picture message" />
</p>

*Screenshots are captured automatically by the emulator tests on every change.*

## Install

Sortbox isn't on the Play Store yet. To try it:

1. Open the [latest debug build](../../releases/tag/latest-debug) on your phone.
2. Download `sortbox-debug.apk` and allow installing from your browser when asked.
3. Open Sortbox and tap **Set as default SMS app**. Android only lets the default SMS
   app send messages and manage your inbox.

Debug builds are signed with a public test key; don't use them for daily driving yet.

## Build from source

Requirements: Android Studio (latest stable) or JDK 17 with the Android SDK.

```bash
git clone https://github.com/anandhalder/sortbox.git
cd sortbox
./gradlew :core:test                # fast classifier and parser tests, no Android needed
./gradlew :app:assembleDebug        # builds app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:connectedDebugAndroidTest   # UI tests on a connected device or emulator
```

## How it's built

```
sortbox/
├── core/   Pure Kotlin: sender parsing, the classifier, OTP, bill, trip and money
│           parsers, spam rules, backup format and the MMS PDU codec. Unit-tested on the JVM.
└── app/    Android app: Jetpack Compose UI, Room for Sortbox's own data, WorkManager for
            reminders and maintenance, and the telephony glue a default SMS app needs.
```

- Messages are **never copied** into Sortbox's database. The system SMS/MMS provider is
  the single source of truth; Sortbox only stores its own state (rules, blocks, stars,
  drafts, schedules).
- Every pull request runs the core tests, a full build, and UI tests on an Android
  emulator. The emulator run publishes an installable APK and screenshots.

## Roadmap

- [ ] Play Store release
- [ ] Translations (Hindi first)
- [ ] Encrypted backups
- [ ] Rich cards for deliveries and orders

Ideas are welcome: [open a feature request](../../issues/new?template=feature_request.yml).

## Contributing

Bug reports, new SMS formats to recognise, and pull requests are all welcome. Please read
[CONTRIBUTING.md](CONTRIBUTING.md) first. Improving how messages are sorted usually only
touches `core/`, which you can test in seconds without an emulator.

## Privacy

Sortbox does not even request the internet permission, and has no analytics or tracking. See
[PRIVACY.md](PRIVACY.md) for exactly what is stored and where.

## License

Sortbox is free software under the [GNU General Public License v3.0](LICENSE).
