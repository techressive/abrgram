# Abrgram · ابرگرام

## Ideal State
### L3 · One sentence
Persian-speaking Android users manage a recoverable personal cloud through Telegram as easily as local files.
### L2 · Summary
A calm Persian Android file manager makes personal Telegram storage approachable.
- Native Persian RTL screens use the name ابرگرام.
- Authentication and transfers connect directly to Telegram.
- Channel metadata preserves folders across installations.
- Offline browsing and clear errors support unreliable connections.
### L1 · Full articulation
The supplied 41-section brief is the product specification. Android 8+, Kotlin, Compose Material 3, TDLib, Room, DataStore, original visual identity, no mandatory backend. Build core functionality first; never fake successful transfers. Samsung My Files, Google Files, Drive and Apple Files are the supplied interaction references. Scope stays inline because no workflow was requested.

## Criteria
- [x] ISC-1 Android project compiles to an installable debug APK.
- [ ] ISC-2 All ordinary screens use Persian resources and RTL with Abrgram branding.
- [ ] ISC-3 Telegram authentication supports phone, code, password and email states without saving secrets.
- [ ] ISC-4 Dedicated private channel is discovered by a versioned marker and prepared automatically.
- [ ] ISC-5 Immutable versioned metadata operations rebuild nested folders from channel history.
- [ ] ISC-6 Upload success requires confirmed content and remote metadata messages.
- [ ] ISC-7 Downloads stream to a user-selected destination and validate SHA-256.
- [ ] ISC-8 Folder creation, rename, move, copy, favorites and trash work without reuploading contents.
- [x] ISC-9 Persian normalization, cycle rejection, conflict handling and replay integrity have automated tests.
- [ ] ISC-10 Home, files, search, settings, list/grid and dark/system themes exist.
- [x] ISC-11 Documentation states configuration, recovery, privacy, verification and unfinished features accurately.
- [ ] ISC-12 Real account, multi-device and physical device acceptance passes.
- [x] ISC-13 End users log in using phone/code and optional Telegram-required verification; no API ID/hash entry exists.
- [x] ISC-14 Release builds reject missing app-publisher Telegram credentials.

## Test Strategy
| isc | type | check | threshold | tool | anchors_to |
| --- | --- | --- | --- | --- | --- |
| ISC-1 | assert | assembleDebug | exit 0 | Gradle | app/build.gradle.kts |
| ISC-2 | manual | RTL and resource review | all ordinary strings | Android device | app/src/main/res |
| ISC-3 | manual | authorized account login | real authorization | Android device | TelegramClient |
| ISC-4 | manual | reconnect and reinstall | same channel | Android device | CloudRepository |
| ISC-5 | assert | event replay tests | all pass | JUnit | FilesystemTest |
| ISC-6 | manual | interrupt and complete upload | only confirmed success | Telegram test account | TransferWorker |
| ISC-7 | manual | download original | equal checksum | Telegram test account | CloudRepository |
| ISC-8 | assert | filesystem mutation tests | all pass | JUnit | FilesystemTest |
| ISC-9 | assert | normalization and conflict tests | all pass | JUnit | FilesystemTest |
| ISC-10 | manual | navigation and settings | device review | Android | AbrgramApp |
| ISC-11 | assert | documentation review | accurate limitations | review | README.md |
| ISC-12 | manual | supplied device scenarios | all pass | authorized devices | DEVELOPMENT_STATUS.md |

## Decisions
- User-provided brief and name are authoritative. No extra sign-off is needed to begin authorized implementation.
- No account credentials are present; test results must distinguish compilation from live Telegram acceptance.
- No unlimited-storage claim: use accurate welcome copy consistent with the brief's service-limit policy.
- Append-only, checksum-protected channel events with deterministic replay; no destructive message deletion in the first version.

## Status
Initial implementation built; 13 filesystem/phone tests pass. Release credential guard verified. Full native acceptance pending; live Telegram credentials/account testing unavailable. Implemented-but-unverified criteria remain unticked. The full brief is not yet accepted; see DEVELOPMENT_STATUS.md.

## Articulation Log
### 2026-12-07 · Login clarification
The user explicitly requires the phone-and-code experience from senapati484/teledrive. Source inspection confirms bundled application credentials, not individual user API registrations. Abrgram uses publisher-provided build-time credentials shared by installations; no API configuration UI is permitted. Do not silently copy the identity of another published Telegram application.

## Verification
2026-12-07: debug assemble passed; 13 JVM tests passed; Android lint passed (0 errors, 56 warnings); release build without publisher credentials correctly rejected. Android 15 emulator installed and resumed MainActivity, welcome action exercised, screenshots at docs/screenshots/welcome.png and docs/screenshots/login-unconfigured.png. Full acceptance remains pending: publisher registration and authorized Telegram account/device tests are unavailable.

## F2 · Private repository and interface demo
User request 2026-12-07: add this project to repository abrgram, keep it closed source, and provide a test version accepting arbitrary phone numbers and activation codes to inspect the interface before API registration.

- [ ] ISC-15 The remote techressive/abrgram repository is private before project content is uploaded.
- [ ] ISC-16 The project source and required assets are committed remotely; local credentials, build output and tool caches are excluded.
- [ ] ISC-17 A separate demo APK accepts arbitrary nonempty phone and code input and opens the existing app interface without Telegram credentials.
- [ ] ISC-18 Demo data, login bypass and local sample generation are absent from debug/release production source sets.
- [ ] ISC-19 Demo browsing, search, create/rename/move/favorites/trash and local import/export are usable without network access, with a persistent Persian demo label.
- [ ] ISC-20 A demo APK is built, installed and exercised on Android; the normal debug build and existing tests continue to pass.

| isc | type | check | threshold | tool | anchors_to |
| --- | --- | --- | --- | --- | --- |
| ISC-15 | assert | repository metadata visibility | private before writes | GitHub API | repository |
| ISC-16 | assert | remote tree and exclusion audit | expected source only | GitHub API and git | .gitignore |
| ISC-17 | assert | arbitrary-input login | phone/code/ready | JUnit and emulator | DemoSession |
| ISC-18 | assert | source set and APK class inspection | no Demo classes in debug/release | Gradle/dex inspection | app/build.gradle.kts |
| ISC-19 | manual | exercise local UI operations offline | pass | Android emulator | DemoRepository |
| ISC-20 | assert | assembleDemo, assembleDebug, unit tests and native launch | pass | Gradle/adb | APK |

Decision: user explicitly authorizes fake authentication only in a separate interface-testing build. The production Telegram login is unchanged. The application code remains proprietary; third-party license notices remain intact.
