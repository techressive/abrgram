# Login without per-user API registration

## What TeleDrive does

Verified against its main-branch `src/lib/telegram/config.ts` and `src/pages/AuthPage.tsx` on 2026-12-07. TeleDrive bundles one application API ID/hash and selects those defaults automatically. Its ordinary visible steps are phone, OTP and optional password. Telegram may additionally require email verification. Base64 in its configuration only obscures literals; it is not encryption and is not what makes login simple.

## Abrgram's equivalent

The app publisher supplies **one Abrgram application API ID/hash at build time**. TDLib receives these automatically in `SetTdlibParameters`. Every installation uses that application identity; each user's Telegram session is separate and stays on their device. The Persian login UI requests only phone number, verification code, and additional verification required by Telegram. No user-facing API fields, bot creation, server address or external account signup is present.

The publisher has provided Abrgram's application credentials. They are configured in the ignored local.properties file for the current main-app build and are not committed to the repository. Release builds reject missing or malformed publisher credentials. Ordinary account sign-in continues to require Telegram's real verification.

## One-time publisher setup

1. Sign in at https://my.telegram.org/apps using the publisher's Telegram account.
2. Register the Abrgram Telegram API application.
3. Save its `api_id` and `api_hash` only in the untracked `local.properties` file under `TELEGRAM_API_ID` and `TELEGRAM_API_HASH`, or configure the corresponding build environment variables.
4. Rebuild and distribute the configured APK. No API values need to be sent to users or entered into the UI.
5. Verify phone, code, password, email, relaunch and logout with an authorized test account before distribution.

There is no need for every user to repeat this process. Do not copy another published app's identity or confuse an application API hash with an individual's Telegram login code/password.

Sources: https://github.com/senapati484/teledrive/blob/main/src/lib/telegram/config.ts ; https://github.com/senapati484/teledrive/blob/main/src/pages/AuthPage.tsx ; https://core.telegram.org/api/obtaining_api_id
