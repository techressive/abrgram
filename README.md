# Abrgram · ابرگرام

Proprietary application. The GitHub repository is private; original source and assets are all rights reserved. Third-party components retain their own licenses.

A native Persian Android file manager backed directly by a personal Telegram account. Kotlin, Jetpack Compose, Material 3 and TDLib; no application server or bot required.

**Development build, not a finished release.** See [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) for what has actually been verified and what remains. There are no sample cloud files or simulated transfers in the application. An unconfigured build displays a Persian explanation instead of pretending login works.

## Interface demo without an API key

Install **ابرگرام آزمایشی**, the separate `app.abrgram.demo` build. Tap the welcome button, enter any nonempty text as the phone number, continue, then enter any nonempty activation code. Both are accepted locally. No Telegram account, API credentials or internet connection is used. A persistent Persian banner identifies this as a local interface demo.

```sh
./gradlew :app:assembleDemo :app:testDemoUnitTest
```

APK: `app/build/outputs/apk/demo/app-demo.apk`. It installs alongside the normal app and uses a separate Android data directory. Its manifest removes the INTERNET permission. Demo authentication, sample generation and local filesystem implementation exist only under `app/src/demo`; normal debug/release source sets use the real Telegram factory under `app/src/real`.

The demo includes locally generated images, text/PDF files, audio/video, an archive, nested/empty folders and a recoverable trash example. You can browse, search, change themes, create/rename/move/copy folders and files, favorite, delete/restore, preview, import from Android pickers and export/share actual local files. Nothing is uploaded to Telegram. Demo state persists between launches. Clearing this demo app’s Android storage resets it.

The production build continues to require real Telegram authentication. There is no setting in the production app to enable the demo login.

## Signing in as a user

Install a configured Abrgram APK, tap «بریم تو کارش!», enter your phone number and the code Telegram sends, then your two-step verification password if enabled. Telegram may also request email verification. Users never obtain or enter an API ID, API hash, bot token or server address.

Like [TeleDrive’s bundled configuration](https://github.com/senapati484/teledrive/blob/main/src/lib/telegram/config.ts), Abrgram uses one application credential pair for its installations. The publisher supplies Abrgram’s own pair once at build time. This is distinct from each user’s private Telegram login. Release builds refuse to proceed without valid publisher configuration.

For the exact source comparison and one-time setup, see [docs/LOGIN.md](docs/LOGIN.md).

## Publisher setup and build

1. Open this directory in Android Studio and select a JDK 17 installation for Gradle.
2. Install Android SDK platform 36 and build tools. Set `sdk.dir` in your untracked `local.properties` to your SDK directory.
3. Register a legitimate developer application at [my.telegram.org](https://my.telegram.org/apps), following [Telegram's API requirements](https://core.telegram.org/api/obtaining_api_id). Configure the developer application once; ordinary users never supply API credentials.
4. Add these lines to **untracked** `local.properties`, or set the equivalent environment variables:

   ```properties
   TELEGRAM_API_ID=your_numeric_application_id
   TELEGRAM_API_HASH=your_application_hash
   ```

5. Run:

   ```sh
   ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   ```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. Install with Android Studio or `adb install -r app/build/outputs/apk/debug/app-debug.apk`. Android 8.0/API 26 or newer; arm64-v8a, armeabi-v7a and x86_64 are packaged. JDK 17, Gradle 8.14.6, AGP 8.13.2 and Kotlin 2.2.21 are pinned for a reproducible SDK 36 toolchain.

Developer API configuration is embedded into the APK as required by a native Telegram client; it is not a substitute for server secrets. Never put session files, account passwords, verification codes or signing keys in source control. See [Telegram API terms](https://core.telegram.org/api/terms).

## Current implementation

- Persian-first RTL interface with Vazirmatn, accessible labels, Persian digits and Persian calendar dates; optional Latin digits.
- Welcome, Telegram phone/code/password/email authentication state handling, automatic private storage channel discovery/creation.
- Home with real storage totals, categories and quick access; file explorer, list/grid layouts, search, sorting and nested breadcrumbs.
- Folder creation, rename, move, copy, favorites, recoverable trash and restoration using remote metadata events.
- Original-quality document uploads, SAF multi-file and tree selection, Android share imports, persistent WorkManager upload queue, foreground transfer notifications and retry.
- SHA-256 verified original downloads to a user-selected SAF destination, offline file storage and native content-URI sharing.
- Image zoom, bounded text and PDF previews, Media3 audio/video playback after download.
- Light/dark/system themes, Wi-Fi-only upload preference and optional user-supplied SOCKS5/MTProto proxy links.

This list describes code paths present, not live-account acceptance results. Read the development status before relying on the app for irreplaceable files.

## Recovery and synchronization

See [docs/FILESYSTEM.md](docs/FILESYSTEM.md). Room is a cache; the private Telegram channel stores both content and versioned metadata. Reinstall, log into the same Telegram account, and the application discovers the marked channel and replays its event history. Nested and empty folders, names, favorites and trash state are represented remotely. Content is not reuploaded for renames, moves or copies.

Do not delete the channel or its messages. Do not alter its description marker. If multiple marked channels exist, initialization stops rather than silently choosing one. Simultaneous first initialization from two devices needs manual resolution; see known limitations.

## Privacy

Telegram sessions remain on the device. TDLib's database key is encrypted with an Android Keystore key; the encrypted key and Telegram database are excluded from Android backups. Codes and two-step passwords are not persisted or logged by Abrgram. Local filenames and offline content are in the Android application sandbox; app-level encryption of cached metadata and offline files is not provided.

The app loads Telegram chat-list metadata to identify an owned private storage channel; it does not fetch unrelated conversation histories or contacts. File content and metadata travel directly between TDLib and Telegram. No advertising, analytics, proprietary authentication server or mandatory subscription is included. Telegram cloud storage is **not end-to-end encrypted by default**. There is no promise of unlimited or permanent storage. Telegram service limits and terms apply.

## Signed releases

Keep the signing keystore outside this repository. Configure environment variables (or untracked `local.properties`): `SIGNING_STORE_FILE` (absolute path), `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.

```sh
./gradlew :app:assembleRelease :app:bundleRelease
```

Android Studio's Generate Signed Bundle / APK flow can also supply a signing configuration. Keep secure backups of the keystore: losing it can prevent updating distributed APKs. Never distribute an unconfigured build as a working Telegram client. Validate the release on physical devices and with an authorized test account before distribution.

## Sources and licenses

The application implementation is original. Reference-project availability, maintenance signals, licensing and design findings are documented in [docs/RESEARCH.md](docs/RESEARCH.md). No code was copied from their application implementations. Selected Apache-licensed AndroidX icon sources retain their original headers; see [docs/MATERIAL_ICONS.md](docs/MATERIAL_ICONS.md). Vazirmatn's SIL OFL is included. TDLib and its community Android AAR use BSL-1.0; see [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md).
