# Personal Assistant

Android 11+ AI chat with encrypted API-key storage. Chat and summaries are stored on
the device; the AI provider receives the context needed to answer. Model availability,
pricing and free-tier quotas change: check the provider before use.

## Features and important limits

- Type, dictate, or use the Live voice screen (Android speech recognition and TTS).
  Bengali recognition and TTS depend on the device's installed services, language
  packs and connectivity. Wake-word listening is active only while the chat screen
  is open and microphone permission is granted; it is not a background hotword service.
- Save multiple provider keys through Check → Save. Auto defaults to known free models.
  Enable paid Auto separately for a provider if you accept possible API charges. A
  consumer subscription does not necessarily include API usage; the app cannot reliably
  infer billing status or entitlement from all providers. Explicit selection overrides Auto.
  Catalogued free/paid labels are estimates, not a billing guarantee. Discovered model
  pricing is unknown. Provider APIs and model identifiers can change.
- History and editable per-chat/global summaries use Room. One chat-summary request is made
  for each batch of six new messages (and one further global-summary request when needed).
  At most one batch is processed per completed turn, limiting bursts after downtime. These
  calls still consume quota and may cost money. Full messages remain in the local archive. The request
  uses LangChain4j ChatMemory, ContentRetriever, PromptTemplate and a streaming model
  adapter; the archive and lexical retriever remain local. Summarization runs in the
  background, and is retried on a later message if interrupted.
  Summaries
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

## Fallback behavior

Configure providers, keys, and their order under Settings → Providers, keys & fallback
order. Within each provider keys are attempted in the chosen order; after three failed
attempts the next enabled, configured provider is selected as active. Across subsequent
requests the key cursor advances so even keys beyond the first three can be reached.
No automatic fallback happens after a reply has started streaming (to avoid repeating
partial output); retry manually. Three attempts may create charges or consume quota.
Remove or disable providers you do not authorize as fallbacks.

The chat pipeline implements LangChain4j's ChatMemory, ContentRetriever and streaming
model interfaces over Room and OkHttp; it does not include autonomous agent tools,
vector embeddings, browsing or Python LangChain. Relevant
older excerpts are selected lexically in addition to the editable summaries and recent
messages. The full history stays in Room, but older long messages are truncated in
model context and summaries; excerpts are retrieved around matching words. No context or
summary can guarantee perfect recall; retrieved context is limited by token budget. The assistant cannot see
images or device content unless those are explicitly supplied through a supported feature.

## Provider selection and web search

Saving a checked API key activates that provider. Auto model selection prefers a
known free model in its latest discovered model list; paid Auto requires explicit opt-in. If discovery succeeds but no
known suitable model is found, choose an accessible model manually instead of silently
using a different provider or a potentially paid model. If discovery is unavailable, Auto reports an error instead of guessing a model; an explicit model selection can still be used. A successful key check does not prove
that every model is available to that account.

Public DuckDuckGo, Google and Brave search pages can be used without an API key. Search
is best-effort: sites can change their HTML, return verification or block automated
requests. The app never bypasses such verification and shows an error when no usable
results are found. Search requests may send the question (up to 400 characters) to
multiple engines in fallback order; snippets and links go to the AI provider. Search
is triggered by the Search chip or, if auto-search is enabled, a small set of phrases
such as "search" or "খুঁজে"; this is a heuristic, not an autonomous browser agent.
Full pages are not read and snippets can be incorrect or adversarial. Attachments and
chat history are not sent to the search engines. The user can disable auto-search in
Settings. Screen vision, cross-app automation, screen-control tools, automatic credential handling and OAuth connectors are not implemented.



## Chat controls and limits

The model picker and provider page display IDs returned by the provider; retrieval
failure is shown instead of silently presenting a stale catalog. A listing is not
a guarantee of chat access or pricing. The chat composer can attach UTF-8 text
files up to 64 KB; their contents are saved in chat history and sent to the chosen
AI provider. Images, PDFs and other binary files are not supported. Think is a
two-pass draft and review using the selected model, not a guaranteed native reasoning mode;
it makes at least one extra API request and can increase cost and latency.
Search supplies public snippets to the model when enabled; no search key is required. Wake-word
recognition works only in the foreground chat screen with mic permission and an
available Android speech service; Bengali recognition depends on the device.

## Live voice

Opening the live voice screen starts listening after Android grants microphone permission.
The conversation alternates listening, an AI request and device text-to-speech, then listens
again. Four pitch/speed presets change the selected device TTS voice; they are not bundled
human voices. A preview button is available. Long replies are queued in chunks. "Interrupt
and speak" is a manual interruption, not automatic full-duplex barge-in.

The optional "Enable background bubble" starts a microphone foreground service while the app
is visible. Android microphone, notification (Android 13+) and display-over-other-apps
permissions must be granted. A persistent notification and draggable bubble provide pause,
resume and stop. The microphone can continue when leaving the app; stop it from either control.
If the foreground service stops or the process is killed, listening stops rather than restarting
silently. Device speech services may reject background recognition or require connectivity;
physical-device testing is essential. The bubble does not read or control other apps.
Voice availability, language support and network use depend on Android speech services.
Auto-search phrases or the Search chip may send voice transcripts to public search engines.


Curated model IDs include entries checked against the community models.dev metadata at
commit `90fb4ba8344fe2d623e8e18cbc68aa9efcc4b769`. They are suggestions, not a live
ranking; an account's returned list and model entitlement can change.
