## Download progress and Telegram avatar (2026-12-08)

Validation: Kotlin compilation and all 52 unit tests passed; source/diff and credential checks passed.

Exports now report TDLib downloaded bytes/total, integrity verification and destination-copy progress after the save-location picker returns. Multiple exports have separate entries; completion/failure removes each entry and uses the existing result snackbar. Cached/offline content goes straight to destination-copy progress. Temporary TDLib listeners are closed in finally; existing checksum verification and session checks remain. Settings loads the current user’s small Telegram profile photo off the UI thread, checks session generation before display and retains a person fallback. No APK or live-device acceptance was performed.

## Startup and cancelled-transfer presentation (2026-12-08)

Cancelled transfers disappear from the transfer list and badge count through the observed UI projection; their durable records remain available to native outbox cleanup. Startup now waits for Telegram authorization restoration on a neutral loading screen, rather than temporarily composing onboarding. Resumed code/password/email challenges and authorization errors route directly to login. Fresh phone login retains the welcome page. The welcome cloud/logo enters with a short scale, rise and tilt animation; brand text and slogan fade/slide in with staggered timing, without delaying the login button or account restoration.

Kotlin compilation and all 52 unit tests passed, including three regression cases for startup restoration, fresh login and restored verification/errors. No APK, device animation capture or live-account acceptance was performed. Unrelated local namespace edits and credentials remain excluded from publication.

## Interface simplification (2026-12-08)

Upload pause/resume/cancel/retry and queue ordering/batch controls use icon buttons with Persian accessibility labels. The welcome/home slogan is exactly «فایل هات، همیشه همرات!» with a separate «رایگان» badge. The home header pairs «ابرگرام» with ABRGRAM. Persian-number selection, simultaneous-upload selection and the temporary-cache section were removed from Settings; existing transfer/cache behavior and stored preferences remain intact. README descriptions were updated accordingly. Focused Kotlin/resource compilation passed; no APK packaging or device visual acceptance was performed. Unrelated local namespace changes remain preserved and excluded from publication.

## Queue, gallery, offline folders and Android picker (2026-12-08)

Implemented persistent pause/resume, queue ordering, atomic batch controls and one-to-three concurrent upload reservations. Active native cleanup retains its slot. Restored clients hold TDLib's network before initialization, reconcile paused/cancelled pending outbox messages locally, then enable networking; real login states enable networking for verification. Resume retains the staged original and uses TDLib's available upload cache; exact byte continuation after backend expiry is not guaranteed.

Gallery cells load real bounded thumbnails; new image/video uploads include a generated thumbnail. Legacy images without thumbnails may be fetched up to 8 MiB; large videos are not fetched just to generate a tile. Type, modified-date, size, favorite and offline filters combine.

Files and folders can be pinned offline. A foreground WorkManager job follows visible descendants and refreshes with cloud changes and periodic work; background timing depends on Android constraints. Overlapping pins preserve shared copies. Temporary media/thumbnail cache uses LRU eviction and a configurable 64 MiB–2 GiB limit. Leases protect readers, active writes and oversized active files; pinned copies are outside the temporary budget. Deferred unpin deletion and re-pin publication are synchronized.

Abrgram is exposed through a MANAGE_DOCUMENTS-protected DocumentsProvider. It supports account-scoped hierarchy/search/recents, seekable read descriptors and Save As for new files through durable drafts and the real upload queue. Existing cloud content is read-only; in-place editing is not implemented. Draft writer claims prevent close/reopen races and stale callbacks. IDs, ancestry and account generations are validated.

Room v1→v2 migration preserves existing nodes, transfer checkpoints and offline copies; it adds queue order, offline pins and provider drafts. Focused Kotlin/Room compilation and all 49 unit tests passed. Android lint passed with zero errors and 48 non-blocking warnings after correcting Android 8–9 video-thumbnail resource cleanup. `python3 scripts/check_migration.py` passed against SQLite, exercising preservation and actual queue SQL. Independent source review reported no remaining material blockers after race fixes. No APK, device UI captures, native transfer or external-app SAF acceptance was performed; the user builds with Android Studio. Local package-ID/import edits remain untouched and excluded from publication.

## Upload cancellation and feature research (2026-12-08)

Queued/waiting/active uploads below 100% expose a Persian Cancel button in the transfer panel. A nonexported receiver applies the same guarded cancellation path to notifications. Cancellation persists the queue status and stops the unique WorkManager job. Pending Telegram message cleanup checks the original temporary ID and never revokes confirmed messages. Late initial send responses are awaited and cleaned up inside the attempt lifetime; retries serialize behind cleanup while different files remain concurrent. Once final publication may have begun, cancellation stays disabled even if confirmation schedules a retry. Confirmed but unpublished physical content may remain in the private channel and can be reused by an explicit retry.

Final focused tests passed (30 tests, zero failures), including six cancellation/control regressions. Independent source review passed. No APK packaging or live Telegram account/device acceptance was performed. Feature proposals and a GitHub Releases updater design are documented in [FEATURE_ROADMAP.md](docs/FEATURE_ROADMAP.md); these proposals are not implemented by this source update. Local package namespace edits were preserved without publishing them.

## Upload progress and Settings footer (2026-12-08)

Per-file progress uses TDLib UpdateFile uploaded-byte counters and WorkManager progress, with percentage, uploaded/total size, measured speed and estimated remaining time. Reports and notifications refresh once per second during upload; preparation and final acknowledgement have separate labels. Speed starts from the first observed counter rather than counting resumed/cached bytes as new traffic. Room's existing schema is preserved. File selection opens the transfer panel. Settings ends with accessible GitHub/Instagram logo buttons and the developer credit.

Focused compilation and unit tests passed (24 tests, zero failures). Independent source review passed after correcting the worker's running status through staging. No live-account upload, native visual acceptance or APK packaging was performed; the user builds with Android Studio. Version remains 0.8.

## Version 0.8 source update

MIT licensing, Abrgram branding/version, Persian default folders, AMOLED background, Help/Privacy and developer profile links are implemented. Network callbacks, serialized authentication, reconnect initialization, incremental history, metadata edit/delete invalidation, confirmed-message filtering and durable flood-wait handling were reviewed. No live Telegram account or multi-device/network acceptance run was performed for this update. No APK was packaged; the publisher builds with Android Studio. Focused `:app:testDebugUnitTest` passed (18 tests, 0 failures), including filesystem integrity and new folder/cursor/pending-message/flood-wait regressions. Independent source review reported no remaining blockers. Tracked source and 111 historical blobs passed the credential scan. Prior runtime evidence below refers to earlier versions.

# Abrgram development status

Updated 2026-12-07. This is an initial implementation, not an accepted production release.

## Verification

- The background main-app credential/removal build completed before the stop request took effect: assembleDebug and all 13 core tests passed. No further APK build is requested; the user will build in Android Studio.
- Filesystem JVM tests: 13 passed, 0 failures, 0 errors. Covers Persian normalization, digit conversion, metadata checksums/tampering, replay ordering, empty/nested folders, duplicate operations/names, cycle prevention, moves/copies retaining original content, trash/restore, hidden-parent rejection safe filenames and Persian/international phone-number normalization.
- Independent source review: completed; issues found in acknowledgement handling, recovery discovery, timeouts, session isolation, durable imports and preview IO were addressed. Live-account validation remains necessary.
- Android lint: passed (`:app:lintDebug`, BUILD SUCCESSFUL), with non-blocking warnings about newer dependency versions, deliberate synchronous session persistence and unused resources.
- Emulator: installed and cold-launched on Android 15, Persian welcome and unavailable-configuration screen captured in `docs/screenshots/`. The welcome action was exercised. No Abrgram crash was logged. The low-memory emulator first boot produced an Android System UI wait dialog, which was dismissed; performance acceptance remains pending.
- Real Telegram authentication, uploads/downloads, reinstall and two-device recovery: **not tested**. Publisher credentials are now configured locally; real account verification and transfers remain untested.
- Physical Android 8+/low-memory, large-file, interruption and low-disk testing: pending.

## Login requirement

The user confirmed the login must match senapati484/teledrive: phone number, verification code, optional two-step password and other verification Telegram requires. No end-user API registration/configuration is allowed. Source inspection confirms TeleDrive bundles application-level credentials. Abrgram follows that model with one publisher-owned credential pair. Publisher credentials are configured in ignored local build settings. The main app uses real TDLib authentication; release builds refuse missing publisher credentials. No other application's published API identity was copied.

## Present in source

Native Android Studio project; Persian RTL Material 3 interface and Vazirmatn; original vector app icon; welcome and TDLib auth states; Keystore-protected session encryption key; dedicated channel discovery and initialization; checksum-protected immutable remote metadata events; Room browsing cache; home and file explorer; nested folders; SAF upload/file/tree pickers; WorkManager queue/checkpoints; confirmed remote publication; verified download/export; rename/move/copy; favorites; trash/restore; search/sort; list/grid; image/text/PDF/media previews; offline save; native sharing; themes and number preference; proxy links; signing configuration and build documentation.

## Remaining before the full supplied brief is accepted

- Verify real phone/code/2FA/email flows using the configured publisher application. Verify code delivery and rate-limit messages on the actual account/DC.
- Execute the entire supplied real-device acceptance matrix with an authorized test account, including reinstall and two devices.
- Optimize history synchronization with incremental replay/checkpoints and indexed queries for very large drives; current implementation rescans the dedicated channel.
- Add a first-initialization race/duplicate-channel recovery picker and richer conflict-resolution UI. A later concurrent duplicate create is rejected, never reported as a successful upload; its physical content may remain orphaned.
- Permanent deletion, empty trash and safe remote garbage collection; currently trash is recoverable and physical content is retained.
- Background/resumable download queue, complete per-byte transfer progress, folder/bulk downloads and bulk share. Upload queue is persistent; downloads currently run while the app is active through TDLib/SAF.
- Automatic photo/video backup, biometric app lock and device-level privacy shielding.
- Remote image/video thumbnails, image-to-image swiping, PDF zoom, true media streaming and background audio service. Current media playback follows a verified download.
- Offline-copy removal UI, richer cache management, recent-open history/clear activity, undo snackbars, photo/profile loading and pull-to-refresh gestures.
- Complete country selector and additional Telegram auth cases beyond phone/code/password/email; never bypass Telegram-required verification.
- Preserve unusual source MIME types across share imports lacking filename extensions, and complete import-grant/device-restart tests.
- Native TDLib binary provenance, 16 KB memory-page compatibility and signed release APK/AAB verification before store distribution.

Do not trust the application as the only copy of important data yet. This status describes the verification boundary, not a claim that the full 41-section specification has passed.


## Main app configuration (2026-12-07)

The user withdrew the separate interface-testing request. Its source, build type, alternate runtime, test fixtures, screenshots and APK were removed from the current project. Only real Telegram authentication remains. Publisher credentials are saved in ignored local.properties and are not committed. At that point the repository remained private and proprietary; version 0.8 supersedes this with MIT licensing and public publication. The user requested source updates only and will build in Android Studio. No new APK or native-login acceptance is claimed for this change. A tracked placeholder-only local.properties.example documents setup; actual credentials remain in ignored local.properties. The staged tree and reachable Git history are scanned before pushing.
