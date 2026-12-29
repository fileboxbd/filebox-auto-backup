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

## Stage 1 (Telegram)
- TDLib 1.8.73, commit `61f2c63ee8aa0020f00d1d937b3eefb47a466767` (Boost Software License 1.0,
  copied to `app/tdlib-prebuilt/LICENSE_1_0.txt` at build time). No prebuilt AAR is used: the
  workflow builds TDLib from that commit with TDLib's own `example/android` scripts
  (`scripts/build-tdlib.sh`), OpenSSL 1.1.1w static, NDK 23.2, API 26, arm64-v8a and armeabi-v7a.
  The SHA-256 of every `.so` is printed in the build log, and every LOAD segment is checked for
  16 KB alignment. TDLib's own CMake links with `-z max-page-size=16384`.
- Login by phone, code, email code, two-step password, or QR from another phone.
- TDLib database encrypted; its key is random and wrapped by Android Keystore.
- Private supergroup "FileBox Backup" (found again if it exists, auto-delete switched off).
- Upload as document with content type detection off, caption JSON, 512 MiB parts,
  permanent message id from `updateMessageSendSucceeded`, flood wait handling.
- Download, join parts, SHA-256 check against the caption. Test screen on the home tab.

## Stage 2 (WhatsApp proof, plain UI)
- No WhatsApp login, no reading or changing of backup files. Finds `com.whatsapp` and
  `com.whatsapp.w4b`, both the new (`Android/media/...`) and old paths, picks the newest msgstore.
- Snapshot = all of `Databases/` and `Backups/` (msgstore-increment files included): fingerprint,
  60 s settle, copy, SHA-256, fingerprint again. Same SHA-256 is not uploaded twice. A manifest
  (`<pkg>/.snapshots/<id>.json`) is uploaded last; verify downloads everything again.
- Media upload with folder structure, without `.Statuses`, `.trash` and hidden files.
- Restore follows section 8.7 step by step, saved after each step. Old `Databases/` is moved to
  `Databases.before-<time>`, never deleted. Uninstall is blocked while media is not uploaded.
- New phone: "Telegram থেকে আনুন" rebuilds the list from captions and manifests.
- Needs phone tests (section 8.8) before stage 3 features are relied on.

## Stage 3 (automatic engine)
- Room tables from section 5 (`source_folder`, `local_file`, `remote_copy`, `data_usage`).
- WorkManager: new photo/video content URI trigger (set again after every run), scan every
  6 hours, WhatsApp chat copy at 2:30 with retries 3:30 and 5:00, big files from 2 a.m. on
  Wi-Fi and charging, "এখনই করুন" as an expedited foreground job (dataSync). Slices of about
  8 minutes; progress saved per file; next slice queued as a new worker.
- Mobile data budget (off/50/100/200/500 MB, default 100), counted from bytes actually sent
  on metered networks. Order: documents, WhatsApp chats, photos; video waits for Wi-Fi; the first
  full backup waits for Wi-Fi.
- Same SHA-256 is never uploaded twice (only a new reference row).
- Watchdog: one notification a day at most when nothing went up for 24 hours, with the reason.
- Battery: exemption request and brand steps (Xiaomi/Redmi/Poco, Realme/Oppo, Vivo, Samsung,
  Tecno/Infinix/itel), with the brand's autostart page or App info as fallback.
- Not yet: Android 14 UIDT job (the expedited foreground job is used instead), deleting old
  snapshots from Telegram (the keep rule is written and tested, deletion is not switched on).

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
