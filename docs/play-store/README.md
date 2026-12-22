# Publishing Sortbox on Google Play

A checklist from a private repo to a Play Store listing. Steps marked **you** need your Google
account or a decision; everything else is in this repo.

## 1. Create the upload key (you, once)

```sh
keytool -genkeypair -v -keystore sortbox-upload.jks -alias sortbox -keyalg RSA -keysize 4096 -validity 10000
```

Keep the file and both passwords in a password manager. **Never commit the keystore.**
Enrol in Play App Signing when you create the app, so Google holds the app signing key and this
file is only the *upload* key, which can be reset if lost.

## 2. Add the GitHub secrets (you, once)

Repository settings > Secrets and variables > Actions:

| Secret | Value |
|---|---|
| `SORTBOX_KEYSTORE_BASE64` | `base64 -i sortbox-upload.jks` output |
| `SORTBOX_KEYSTORE_PASSWORD` | keystore password |
| `SORTBOX_KEY_ALIAS` | `sortbox` |
| `SORTBOX_KEY_PASSWORD` | key password |

## 3. Build a signed bundle

Push a tag: `git tag v1.0.0 && git push origin v1.0.0`. The **Release** workflow builds
`app-release.aab`, signed with the upload key, with the version taken from the tag, and attaches
it to a draft GitHub release. Locally you can do the same with the four values in
`~/.gradle/gradle.properties` (`sortbox.keystore`, `sortbox.keystorePassword`,
`sortbox.keyAlias`, `sortbox.keyPassword`) and `./gradlew :app:bundleRelease`.

Every pull request also builds an unsigned, R8-shrunk release APK, so shrinking problems show
up in CI.

## 4. Play Console (you)

1. Create the app: name, default language English (India), free, app.
2. **Privacy policy URL**: host [`privacy-policy.html`](privacy-policy.html) on a public URL
   (GitHub Pages needs a public repo or a paid plan; any static host works) and paste the link.
3. **SMS and Call Log permissions declaration**: use [`sms-permission-declaration.md`](sms-permission-declaration.md).
   Sortbox qualifies as a **default SMS handler**. Record the short demo video it describes.
4. **Data safety**: answer as in [`data-safety.md`](data-safety.md).
5. **Exact alarm permission**: declare "user-scheduled messages" as the core use (see the declaration doc).
6. **Store listing**: text in [`store-listing.md`](store-listing.md); screenshots from the latest
   `pr-N-debug` / `latest-debug` release (taken by the emulator tests).
7. **Content rating** questionnaire: communication app, no user-generated public content.
8. **Target audience**: 18+ is simplest for a finance-reading SMS app.
9. Start with **internal testing**, then closed testing. New personal developer accounts must run a
   closed test with at least 12 testers for 14 days before production.

## Before the first public release

- Replace the destructive Room migration (`fallbackToDestructiveMigration`) with real
  migrations, so updates never wipe rules, folders, pins or schedules.
- Have native speakers review `values-hi/strings.xml`.
- Pick the final app name and check the trademark.
