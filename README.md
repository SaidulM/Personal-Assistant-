# Personal Assistant

Android 11+ AI chat with encrypted API-key storage. Chat and summaries are stored on
the device; the AI provider receives the context needed to answer. Model availability,
pricing and free-tier quotas change: check the provider before use.

## Features and important limits

- Type, dictate, or use the Live voice screen (Android speech recognition and TTS).
  Bengali recognition and TTS depend on the device's installed services, language
  packs and connectivity. Wake-word listening is active only while the chat screen
  is open and microphone permission is granted; it is not a background hotword service.
- Save multiple provider keys through Check → Save. Auto prefers a catalogued free
  model where available and otherwise uses the provider's default, which may be paid.
  Catalogued free/paid labels are estimates, not a billing guarantee. Discovered model
  pricing is unknown. Provider APIs and model identifiers can change.
- History and editable per-chat/global summaries use Room. Older messages are folded
  into chunks by the selected model, which makes additional API calls; this is a
  lightweight LangChain-style implementation, **not the LangChain library**. Summaries
  can omit details and do not guarantee perfect recall or lower rate-limit use.
- Optional Bengali translation sends text to the third-party MyMemory service as well
  as the AI provider. It is off by default. Avoid using it for sensitive text. The
  English response streams first and is replaced by the Bengali translation afterward;
  if translation fails, the original remains. Currently only navigation labels are
  localized to Bengali; other UI text is in English.
- The updater checks GitHub's latest **published, non-prerelease** numeric version tag
  and offers its APK for download; Android requires user confirmation to install. The
  existing `latest-apk` is a debug prerelease and is not a versioned production release.
  Android only permits upgrades signed with the same signing key. CI debug keys are
  ephemeral, so production updates require a consistently signed release APK.

## Security and privacy

API keys are encrypted using Android Keystore-backed EncryptedSharedPreferences and
excluded from backup. They are sent to the chosen provider to authenticate requests;
no storage or app can guarantee protection against a compromised device. Chat history
and memory are stored in the app's local Room database and are not end-to-end encrypted.
Android recognition may send audio to its speech service. Read the relevant providers'
privacy policies before sending sensitive data.

## Build

Open in Android Studio (JDK 17, Android SDK 34). If the Gradle wrapper is absent,
run `gradle wrapper --gradle-version 8.7`, then `./gradlew assembleDebug`. CI builds
branch APKs as workflow artifacts; only main publishes the debug `latest-apk` asset.
That existing debug APK may be an older build and is not a verified v2 release.

Add providers in `ProviderCatalog.kt` and provider protocols in `ProviderClient.kt`.
