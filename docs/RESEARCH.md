# Reference research

Checked 2026-12-07 using GitHub repository metadata, READMEs and selected implementation/tests. Push dates indicate recent repository activity, not reliability or a security audit. Raw research inputs are in the local ignored `.tools/research` directory.

| Project | Available / archived | Last pushed | License signal | Findings and decision |
| --- | --- | --- | --- | --- |
| [caamer20/Telegram-Drive](https://github.com/caamer20/Telegram-Drive) | Available, not archived | 2026-11-29 | GitHub reports Other / NOASSERTION | Tauri/Rust application; reviewed auth.rs and folder_layout.rs. Its desktop account and folder machinery is not an Android/TDLib implementation. No code reused because the license signal needs separate legal clarification. |
| [tgdrive/teldrive](https://github.com/tgdrive/teldrive) | Available, not archived | 2026-12-02 | No license detected by GitHub API | Go backend with PostgreSQL, web auth and upload-completion receipt tests. Useful emphasis on durable publication receipts; a mandatory backend/database conflicts with this brief. No code reused. |
| [Mahmud0808/TeleDrive](https://github.com/Mahmud0808/TeleDrive) | Available, not archived | 2026-12-06 | Apache-2.0 | Native/KMP engine, private Telegram channel, caption metadata, folder tree, transfers and optional encryption; README and Android storage/transfer code inspected. Confirms device-local paths differ and storage metadata belongs remotely. Original simpler implementation chosen. |
| [senapati484/teledrive](https://github.com/senapati484/teledrive) | Available, not archived | 2026-12-05 | GPL-3.0 | Tauri/React/GramJS; examined folder/orphan recovery, flood-wait and upload retry tests. These motivate explicit idempotency and recoverability tests. No GPL application code reused. |
| [tdlib/td](https://github.com/tdlib/td) | Available, not archived | 2026-12-01 | BSL-1.0 | Official asynchronous Telegram library. Auth, send acknowledgement, document upload, history, channel ownership and download APIs checked against the official schema and the actual packaged Java signatures. Used through the Android AAR below. |

## Integration verification

- Official [TDLib getting started](https://core.telegram.org/tdlib/getting-started), [API schema](https://github.com/tdlib/td/blob/master/td/generate/scheme/td_api.tl), and [developer application registration](https://core.telegram.org/api/obtaining_api_id).
- Published Android artifact: `io.github.tdlib-android:core:0.1.1`, [upstream](https://github.com/AkashPriyadarshii/tdlib-android). Inspected POM, native ABI contents and `javap` signatures of the packaged Java API before implementing. This is a community build, not an official Telegram Maven distribution. Native-library provenance and 16 KB page compatibility must be validated before a store release.
- The packaged API uses `InputMessageDocument(InputDocument, FormattedText)` and includes a `MessageTopic` on `SendMessage`; implementation follows those actual signatures rather than older examples.
- Modern Android dependencies and Compose BOM were checked against official Android documentation and resolved by Gradle. The project pins a compatible SDK 36 toolchain rather than mixing incompatible compiler/library generations.

No source from the four reference applications is shipped. Only TDLib's published artifact, Android dependencies and explicitly documented licensed font/icon assets are reused.

## Phone-only login follow-up

The user singled out senapati484/teledrive for its login experience. Inspected `src/lib/telegram/config.ts`, `client.ts`, `loginFlow.ts`, `src/pages/AuthPage.tsx` and `src/stores/authStore.ts` on 2026-12-07. Its defaults decode one built-in application API ID/hash, overridden at build time or from its local vault. The credentials are for the application, not an API registration each user must complete. Base64 is reversible obfuscation, not encryption.

Abrgram adopts that UX and application-level credential model with its own publisher configuration. It does not embed another app’s identity. Native TDLib handles the auth state machine instead of copying GPL GramJS/Tauri implementation code. Release build validation blocks missing publisher credentials; no API ID/hash fields exist in the user interface.
