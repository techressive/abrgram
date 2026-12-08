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

## F2 · Private repository
- [x] ISC-15 The remote techressive/abrgram repository is private before project content is uploaded.
- [x] ISC-16 The project source and required assets are committed remotely; local credentials, build output and tool caches are excluded.

## F3 · Real Telegram configuration
User steering on 2026-12-07 supersedes the earlier interface-testing request: remove that variant and configure only the main application using the publisher credentials supplied privately. ISC-17 through ISC-20 are withdrawn by that instruction; IDs are retained in history and not reused.

- [x] ISC-21 No test-only login bypass, sample-data backend, alternate package, or related APK remains in the current project.
- [x] ISC-22 Publisher Telegram credentials are configured only in ignored local build settings and included in the main APK.
- [ ] ISC-23 Deferred by user instruction: the user will build the main app in Android Studio; current source is wired exclusively to real TDLib authentication.
- [x] ISC-24 The private repository contains the removal/configuration-source changes with no credential literals.

| isc | type | check | threshold | tool | anchors_to |
| --- | --- | --- | --- | --- | --- |
| ISC-21 | assert | source/variant/APK scan | no bypass/classes/assets | Gradle and source inspection | app/src/main |
| ISC-22 | assert | ignored local properties and generated build configuration | configured, not tracked | git and Gradle | local.properties |
| ISC-23 | assert | assembleDebug and testDebugUnitTest, native phone state | pass | Gradle/Android | main APK |
| ISC-24 | assert | private remote tree and credential scan | source only, private | GitHub API and git | repository |

Decision: only real Telegram authorization is permitted in the current app. API credentials are publisher build configuration; account verification is performed by Telegram. Credentials are never added to tracked source or documentation.

User steering: source-only delivery; stop local APK builds. Preserve credentials only in ignored local.properties. The user will manage repository visibility. Do not commit credentials or alter visibility.

## F4 · Abrgram 0.8
User request: open-source release; visible name Abrgram; version 0.8; privacy and help explaining direct Telegram storage and no developer access; developer attribution and GitHub/Instagram profile icons; persistent default root folders عکس ها, ویدیو ها, فایل ها; AMOLED-black dark background; investigate connectivity and apparent metadata errors. Source-only delivery remains in effect: no APK packaging.

- [ ] ISC-25 Abrgram has an MIT license and a publicly accessible GitHub repository, with publisher credentials and release outputs excluded.
- [ ] ISC-26 Android/version UI reads Abrgram 0.8 and About shows توسعه دهنده: حسین امجد Techressive with working profile links.
- [ ] ISC-27 Persian help/privacy accurately describes no developer backend/analytics, Telegram's access and encryption limits, and recoverable metadata messages.
- [ ] ISC-28 Default root folders are remotely committed once, recover across devices, and respect existing user folders, renames and deletions.
- [ ] ISC-29 Dark app background is exactly #000000.
- [ ] ISC-30 Network changes notify TDLib, offline initialization retries, and warm transfers avoid repeated full channel discovery/history scans.
- [ ] ISC-31 Metadata integrity, compatibility and history pagination have regression tests; legacy records remain recoverable.

| isc | type | check | threshold | tool | anchors_to |
| --- | --- | --- | --- | --- | --- |
| ISC-25 | assert | secret scan/license/visibility | no keys, MIT, public | Git/GitHub | LICENSE |
| ISC-26 | manual | resource and settings inspection | exact version/attribution, icons and URLs | source review | SettingsScreen |
| ISC-27 | manual | privacy/help consistency with actual data paths | accurate, no unsupported promises | source review | strings.xml |
| ISC-28 | assert | default-folder idempotence/collision tests | pass | JUnit | DefaultFolders |
| ISC-29 | assert | dark color definition | black | source review | Theme.kt |
| ISC-30 | assert | retry/pagination tests and connection review | pass | JUnit/review | TelegramClient/CloudRepository |
| ISC-31 | assert | wire/pagination regression tests | pass | JUnit | FilesystemTest |

Decisions: use MIT for the original application; keep third-party notices. Do not delete the user's channel/messages or alter unrelated release outputs. Preserve legacy metadata wire text and checksum validation; explain its role and improve Telegram message formatting without breaking recovery. Account-level live networking tests require an authorized device/account; do not claim those based on source tests alone.

F4 validation: `:app:testDebugUnitTest` passed, 18 tests / 0 failures. Independent auth/sync source review passed after acknowledgement-generation correction. Staged source and all 111 historical blobs contain no supplied API values or common credential patterns. No APK packaged and no live-account/device acceptance claimed. Public visibility is verified separately after upload.

## F5 · Live upload details and Settings footer
User request (2026-12-08): each selected upload has a progress bar, upload speed and uploaded amount; move the developer credit to the end of Settings and display only GitHub/Instagram logos. Existing source-only delivery remains in effect; user builds the APK in Android Studio.

- [x] ISC-32 Each upload shows actual Telegram uploaded bytes / total bytes, percentage and a progress bar; preparing and final confirmation are identified separately.
- [x] ISC-33 Each active upload shows measured speed and estimated remaining time when available, without counting resumed/cached bytes as new network traffic.
- [x] ISC-34 Upload progress remains independent for concurrent files, refreshes at most once per second, and listeners stop when a send finishes or fails.
- [x] ISC-35 Settings ends with the developer credit and two icon-only profile links with accessible labels, after all settings/actions.

| isc | type | check | threshold | tool | anchors_to |
| --- | --- | --- | --- | --- | --- |
| ISC-32 | assert | counters, percent bounds, phase wiring | actual bytes, no simulated increments | JUnit/source review | UploadProgress/UploadWorker/TransferRow |
| ISC-33 | assert | resumed baseline, stall and ETA tests | correct byte delta over monotonic time | JUnit | UploadMeter |
| ISC-34 | manual | per-file subscriptions, worker progress and cleanup | isolated; one-second reporting; finally cleanup | source review | TelegramClient/UploadWorker |
| ISC-35 | manual | Settings source order and icon semantics | credit/footer last; no visible profile words | source review | SettingsScreen |

Decisions: use TDLib file updates and WorkManager progress, preserving the existing Room schema and real authentication. The existing app and the user's stated behavior are the design reference. Source-only validation supersedes native packaging/visual acceptance; no live-upload or rendered-device claim without device evidence. Keep version 0.8 unless the user requests a version change.

F5 validation (2026-12-08): final `:app:testDebugUnitTest` passed (24 tests, zero failures). Six new upload-meter tests cover resumed counters, stalls, clock/counter resets, bounds, concurrent files and ETA. Independent source review found and verified a fix for the fresh-worker status returning to queued after staging; no remaining blockers. Footer order and accessible icon-only links were source-reviewed. Native visual/live-upload acceptance was not run because source-only delivery remains the user’s instruction; no APK was packaged.

## F6 · Cancel uploads from the transfer panel
User request (2026-12-08): an upload cannot currently be cancelled from the app. Add a visible cancel action and stop the actual pending Telegram send; research feature additions and Settings-based app updates separately. Preserve local namespace changes and source-only delivery.

- [x] ISC-36 Queued, waiting and uploading files have a visible Persian cancel action; completion/final publication cannot be cancelled as if still pending.
- [x] ISC-37 Cancelling persists a terminal queue status, cancels the unique WorkManager job and removes only an unconfirmed pending Telegram upload message, including a late send response.
- [x] ISC-38 Retrying waits for the old attempt's cleanup; attempts for different files remain concurrent. Cancellation cannot turn confirmed metadata into a false success or delete confirmed file content.

| isc | type | check | threshold | tool | anchors_to |
| --- | --- | --- | --- | --- | --- |
| ISC-36 | assert | cancellation policy and UI/notification wiring | allowed only before finalization | JUnit/source review | TransferRow/UploadWorker |
| ISC-37 | manual | request cancellation and abandoned response handling | pending-only deletion; queued status durable | source review | TelegramClient/CacheDao |
| ISC-38 | assert | keyed attempt gate and worker checkpoints | same file serial, different files concurrent | coroutine tests/review | TransferGate/UploadWorker |

Decisions: do not implement every researched feature or an updater until requested. A cancelled confirmed document may remain as unreferenced physical data in the private storage channel; never delete already confirmed messages to pretend a send was undone. Source-only checks remain in effect; no APK packaging or live-account claims.

F6 validation (2026-12-08): final focused compilation/unit tests passed, 30 tests / zero failures. Six cancellation/gate tests include the late native response window, cleanup ordering, client closure, cancellation policy and final-publication retry protection. Independent source review found no remaining blockers after fixes. No APK, device capture or live Telegram cancellation acceptance was performed. Local package-ID/import edits remain untouched and are excluded from this publication.

## F7–F10 · Queue, gallery, offline folders and Android picker
User request (2026-12-08): implement Pause/resume and queue controls; Gallery thumbnails and better filters; Offline folders and cache limits; Android file-picker integration. Preserve local namespace edits, publisher credentials and source-only delivery.

- [x] ISC-39 Paused uploads persist without automatic retry, stop pending sends and resume through the existing guarded attempt lifecycle.
- [x] ISC-40 Queue order, batch pause/resume/cancel/retry and bounded concurrent uploads survive process restart without duplicate publication. The concurrency setting is hidden per the subsequent interface request.
- [x] ISC-41 Image/video tiles display genuine available thumbnails; filters combine type, date, size, favorites and offline availability.
- [x] ISC-42 Pinned folders recursively download visible descendants, retain empty folders and refresh in the background as cloud contents change.
- [x] ISC-43 Cache limits evict least-recently-used temporary media/thumbnail files while protecting pinned files and active readers.
- [x] ISC-44 Android's file picker exposes the authenticated account's visible hierarchy and supports read access and saving new files through the real upload queue.
- [x] ISC-45 Provider IDs enforce account-session boundaries, tree grants and safe names; pending saves are durable and never advertised as confirmed cloud files.
- [x] ISC-46 Room v1 upgrades preserve existing nodes, transfer checkpoints and offline copies; new tables/queue ordering are migrated explicitly.

| isc | type | check | threshold | tool | anchors_to |
| --- | --- | --- | --- | --- | --- |
| ISC-39 | assert | control policies and guarded cleanup tests | paused never runs until resumed | JUnit/review | UploadWorker/Queue |
| ISC-40 | assert | queue ordering and slot planning | no duplicate active ID; bounded slots | JUnit/review | UploadQueue |
| ISC-41 | assert | combined filter tests and thumbnail source review | real media; bounded fallback downloads | JUnit/compile | Gallery |
| ISC-42 | assert | descendants/overlapping-pin tests and worker review | visible descendants; session safe | JUnit/review | OfflineWorker |
| ISC-43 | assert | LRU, leased-file and oversized-file cases | temporary cache bounded after release | JUnit | MediaCache |
| ISC-44 | manual | SAF provider contracts and queue publication | correct flags; seekable reads; Save As | source review/compile | AbrgramDocumentsProvider |
| ISC-45 | assert | document ID/name/session tests and provider review | reject stale/malformed IDs and hidden nodes | JUnit/review | ProviderRules |
| ISC-46 | assert | SQLite migration preservation and Room compilation | old data retained; defaults match | SQLite/KSP | Database |

Decisions: paused sends are removed from TDLib's pending queue; resume reuses the staged original and TDLib's available upload cache, without promising an exact byte offset after backend expiry. Android picker opens existing files read-only and supports saving new files; in-place editing of existing content requires a separately versioned metadata operation. Cache limits cover app-managed temporary media/thumbnails; pinned offline copies remain until explicitly unpinned. No fake thumbnails or transfers, APK packaging, or live-device acceptance claims.

F7–F10 validation (2026-12-08): final focused compilation/Room KSP and 49 unit tests passed. Android lint passed with zero errors (48 non-blocking warnings). Migration preservation and queue SQL passed in-memory SQLite. Independent source review found no remaining material blockers after fixes to outbox restoration, bulk stop IDs, native cleanup slot accounting, session-fenced offline writes, provider writer claims/ancestry and cache lease publication/deferred deletion. Source-only delivery remains the user’s instruction; no APK packaging, rendered-device or live-account acceptance is claimed.

Interface revision (2026-12-08): transfer controls are icons with localized accessibility descriptions; the slogan reads «فایل هات، همیشه همرات!» beside a distinct «رایگان» badge; the top header uses «ابرگرام» and ABRGRAM. Settings no longer exposes Persian-number, concurrent-upload or temporary-cache controls. Existing background policies/preferences remain. Kotlin/resource compilation and source/diff checks passed; no APK or live-device visual validation was requested or performed.

Startup/cancellation revision (2026-12-08): cancelled transfers leave the UI list/count while durable cancellation records remain for outbox cleanup. Authorization restoration renders a neutral loader; only a fresh phone-login/unconfigured state can show Welcome, and existing verification challenges bypass onboarding. Welcome uses finite logo and staggered text entrance animations; routing and the login action do not wait for them.

Validation: Kotlin compilation and 52 unit tests passed, including restoration/fresh-login/verification routing regressions. Source inspection confirms the transfer-list projection and badge share the same cancellation filter. No APK or device animation acceptance was performed.

Download/avatar revision (2026-12-08): show real downloaded bytes and destination-copy progress for exports; distinguish waiting/verification; clean up listeners and individual progress entries. Show current Telegram profile photo in Settings with session fencing and a fallback. Preserve local namespace edits, publisher secrets and source-only delivery.
