# Personal Assistant

A private, ChatGPT-style AI chat app for **Android 11+** (API 30+). Type messages or
speak — your voice is transcribed on-device and sent as text. Bring your own API keys
from any provider (free or paid); keys are stored **encrypted on the device** and are
never baked into the app.

## Features

- **Text chat + voice transcription** — mic button uses Android speech recognition to
  turn speech into editable text before sending.
- **Wake word** — set the agent's name (Settings). With wake-word listening on, the mic
  waits for that name, then captures your question and answers automatically.
- **12 providers, free + paid** — OpenAI, Anthropic (Claude), Google Gemini, Groq,
  OpenRouter, Together AI, Mistral, DeepSeek, xAI (Grok), Cohere, Hugging Face, and
  local Ollama. Every model is labelled **FREE** or **PAID**.
- **Check → Save → Pick model flow** — paste a key, tap *Check* (it is verified against
  the provider), then *Save* appears. After saving, choose a model — or leave it on
  **Auto (best model)**. You can also switch provider/model from the chat screen.
- **Multiple keys per provider** — save several keys; if one is rejected, the app
  automatically rotates to the next.
- **Editable memory** — LangChain-style *ConversationSummaryBufferMemory*: recent
  messages are kept verbatim, older ones are folded into a rolling summary, plus
  long-term facts you can add/edit/delete in the Memory tab.
- **Optional read-aloud** — text-to-speech for replies.
- **Security hardening** — see below.

## Security model

| Layer | What it does |
|---|---|
| `SecureKeyStore` | API keys live in **EncryptedSharedPreferences** (AES-256-GCM, key in Android Keystore). Never plain text. |
| Backup rules | Keys are **excluded from cloud backup / device transfer**. |
| Network config | **HTTPS only**; plain HTTP is allowed solely to `localhost` / `10.0.2.2` (local Ollama). |
| Logging | No key is ever logged; release builds **strip all `Log` calls** via ProGuard. |
| Release build | R8 obfuscation + resource shrinking enabled. |
| Key handling | Keys are attached to requests at runtime only; the APK contains **zero** hardcoded keys. |
| Key rotation | On 401/403 the next saved key for that provider is tried automatically. |

## Download the APK (no build needed)

Every push to `main` (or this branch) automatically builds a debug APK with
GitHub Actions and publishes it to the **`latest-apk`** release:

👉 **https://github.com/SaidulM/Personal-Assistant-/releases/tag/latest-apk**

Download `app-debug.apk`, copy it to your phone (Android 11+), and install it.
You can also find it under **Actions → latest run → Artifacts**.

## Build & run

1. Open this folder in **Android Studio** (Ladybug or newer) and let it sync.
   - If you use the CLI instead, first run `gradle wrapper --gradle-version 8.7`
     to generate the wrapper, then `./gradlew assembleDebug`.
2. Run on a device/emulator with **Android 11 (API 30) or higher**.
3. Open the **Providers** tab, expand a provider, paste your API key, tap **Check**,
   then **Save**, pick a model (or keep *Auto*), and start chatting.

> No API keys are included in this repository. Get your own from each provider's
> dashboard (links are shown in the app next to every provider).

## Project structure

```
app/src/main/java/com/personalassistant/
├── MainActivity.kt                  # single-activity Compose app
├── PersonalAssistantApp.kt          # manual DI container
├── data/
│   ├── api/
│   │   ├── ProviderCatalog.kt       # all providers + models (FREE/PAID, best model)
│   │   ├── ProviderClient.kt        # HTTP calls, key validation, error mapping
│   │   ├── ApiModels.kt             # request/response DTOs
│   │   └── ChatRepository.kt        # orchestration + key rotation
│   ├── prefs/
│   │   ├── SecureKeyStore.kt        # encrypted API-key storage
│   │   └── AppPreferences.kt        # non-sensitive settings (DataStore)
│   ├── db/AppDatabase.kt            # Room: messages, facts, summary
│   └── memory/MemoryManager.kt      # summary-buffer memory
└── ui/
    ├── navigation/AppNav.kt         # bottom-bar navigation
    ├── screens/                     # Chat, Providers, Memory, Settings
    ├── viewmodels/                  # one ViewModel per screen
    └── voice/                       # SpeechRecognizer transcription + TTS
```

## Extending

- **Add a provider**: add one entry to `ProviderCatalog.providers` (base URL, auth
  style, models with `isFree`, and `bestModelId`). The UI builds itself from the list.
  Any OpenAI-compatible endpoint works with `AuthStyle.BEARER`; use `AuthStyle.ANTHROPIC`
  for Anthropic-style APIs.
- **Add a screen**: create the composable + ViewModel, then add a tab in `AppNav.kt`.
- **Memory tuning**: buffer size and summary behaviour live in `MemoryManager` and the
  Memory tab.
