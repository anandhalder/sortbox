# Contributing to Sortbox

Thanks for helping. This guide covers how to report problems, suggest features, and send
code.

## Reporting a bug

Use the [bug report form](../../issues/new?template=bug_report.yml). Include your phone
model, Android version and which Sortbox build you installed, plus steps to reproduce.

**Never paste real messages, OTPs, account numbers or phone numbers.** Replace them with
made-up values that keep the same shape, e.g. `Rs 1,234.00 debited from A/c XX0000`.

## A message landed in the wrong tab

This is the most useful report you can send. Open a
[misclassified message issue](../../issues/new?template=misclassified_sms.yml) with:

- the sender ID (e.g. `AD-HDFCBK`), and
- the message text with personal details replaced.

## Development setup

1. Install the latest Android Studio, or JDK 17 plus the Android SDK.
2. Clone the repo and open it in Android Studio.
3. Run the fast tests: `./gradlew :core:test`.

### Where things live

| Change | Look in |
|---|---|
| How messages are sorted | `core/.../MessageClassifier.kt`, `SenderId.kt` |
| OTP, bill, trip, event or money parsing | `core/.../OtpExtractor.kt`, `Insights.kt`, `Money.kt` |
| Screens | `app/src/main/java/app/sortbox/sms/ui/` and feature folders |
| Sending, receiving, MMS | `app/.../telephony/` |

### Tests

- Every parser change needs a unit test in `core/src/test`, using **made-up** sample texts.
- UI changes should keep `app/src/androidTest/.../MessagingSmokeTest.kt` passing; add a
  step there for new screens.
- CI runs both on every pull request and attaches an installable APK and screenshots.

## Pull requests

1. Fork, then branch from `main`.
2. Keep each PR to one change, with a clear title and a description of what and why.
3. Make sure `./gradlew :core:test :app:assembleDebug` passes locally.
4. Fill in the PR template. A maintainer will review it.

## Code style

- Kotlin official style (Android Studio's default formatter).
- Write comments that explain *why*, not what.
- No new network access, analytics or tracking. Sortbox works fully offline by design.

## Code of conduct

By taking part you agree to our [Code of Conduct](CODE_OF_CONDUCT.md).
