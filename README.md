# FileBox Auto Backup (source)

Kotlin + Jetpack Compose (Material 3, own theme), Hilt, Navigation Compose.
App ID `shop.fileboxbd.autobackup`, minSdk 26, target/compile SDK 36.
ABI split APKs (arm64-v8a, armeabi-v7a) plus one universal APK.

## Stage 0 (this commit)
- Theme colours, shapes and Bangla typography from section 10 of the brief.
- Fonts bundled in `app/src/main/res/font`: Hind Siliguri 400-700 (Bengali + Latin
  subsets merged) and Inter 400-700, both SIL Open Font License, taken from the
  Fontsource npm packages and converted from woff2 to ttf.
- Empty home screen (no backup yet), bottom menu: home, files, WhatsApp, papers.
- `BanglaFormat` (Bangla digits, "১২,৪৮০টি", "৪৩ GB") with unit tests.
- `LicenseGate` interface with an always-open implementation (section 18).
- No permissions yet. `allowBackup=false`.

## Secrets (never in code)
Read from `local.properties` on a PC, or from environment variables / GitHub Secrets:
`TG_API_ID`, `TG_API_HASH`, `FILEBOX_KEYSTORE_FILE`, `FILEBOX_KEYSTORE_PASSWORD`,
`FILEBOX_KEY_ALIAS`, `FILEBOX_KEY_PASSWORD`. In GitHub the keystore goes in as
`FILEBOX_KEYSTORE_BASE64`. `api_id` and `api_hash` end up inside the APK and can
be pulled out by a determined person; R8 is on for release builds.

## Build
- GitHub Actions: `.github/workflows/build.yml` builds on every push to `main`
  and uploads the APKs as the artifact `filebox-auto-backup-apk`.
- Locally: `./gradlew assembleRelease` (needs Android SDK 36 and JDK 17).

## Not checked yet
This project was written in a sandbox that cannot reach Google's Maven, so it has
not been compiled yet. The first GitHub Actions run is its first compile.
