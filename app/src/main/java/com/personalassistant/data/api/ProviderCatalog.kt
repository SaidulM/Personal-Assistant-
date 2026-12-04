package com.personalassistant.data.api

/**
 * Every supported AI provider, its models and whether each model is free or paid.
 * To add a new provider later, just add one entry here — the UI builds itself from this list.
 */
data class ModelInfo(
    val id: String,
    val displayName: String,
    val isFree: Boolean,
    val contextWindow: String = ""
)

enum class AuthStyle { BEARER, ANTHROPIC, NONE }

data class Provider(
    val id: String,
    val name: String,
    val description: String,
    val baseUrl: String,
    val authStyle: AuthStyle,
    val models: List<ModelInfo>,
    /** Model used when the user picks "Auto (best model)". */
    val bestModelId: String,
    /** Best FREE model — auto-selected when the user has not picked a model. */
    val bestFreeModelId: String? = null,
    val keyHint: String,
    val keyHelpUrl: String,
    val requiresKey: Boolean = true,
    val isLocal: Boolean = false
) {
    fun modelById(id: String): ModelInfo? = models.firstOrNull { it.id == id }
    fun bestModel(): ModelInfo = modelById(bestModelId) ?: models.first()
    fun bestFreeModel(): ModelInfo? = bestFreeModelId?.let { modelById(it) }
        ?: models.firstOrNull { it.isFree }

    /** Default when nothing is selected: best free model, else the best model. */
    fun defaultModel(): ModelInfo = bestFreeModel() ?: bestModel()
}

object ProviderCatalog {

    val providers: List<Provider> = listOf(
        Provider(
            id = "openai",
            name = "OpenAI",
            description = "GPT models (paid)",
            baseUrl = "https://api.openai.com/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "gpt-6.2-astra",
            keyHint = "sk-...",
            keyHelpUrl = "https://platform.openai.com/api-keys",
            models = listOf(
                ModelInfo("gpt-6.2-astra", "GPT-6.2 Astra", false),
                ModelInfo("gpt-6.2-sol", "GPT-6.2 Sol", false),
                ModelInfo("gpt-6.1-sol", "GPT-6.1 Sol", false),
                ModelInfo("gpt-5.6", "GPT-5.6", false),
                ModelInfo("gpt-4.1", "GPT-4.1", false, "1M"),
                ModelInfo("gpt-4.1-mini", "GPT-4.1 mini", false, "1M"),
                ModelInfo("gpt-4o", "GPT-4o", false, "128K"),
                ModelInfo("gpt-4o-mini", "GPT-4o mini", false, "128K"),
                ModelInfo("o4-mini", "o4-mini", false, "200K"),
                ModelInfo("gpt-4.1-nano", "GPT-4.1 nano", false, "1M")
            )
        ),
        Provider(
            id = "anthropic",
            name = "Anthropic (Claude)",
            description = "Claude models (paid)",
            baseUrl = "https://api.anthropic.com/v1",
            authStyle = AuthStyle.ANTHROPIC,
            bestModelId = "claude-opus-5-5",
            keyHint = "sk-ant-...",
            keyHelpUrl = "https://console.anthropic.com/settings/keys",
            models = listOf(
                ModelInfo("claude-opus-5-5", "Claude Opus 5.5", false),
                ModelInfo("claude-sonnet-5-5", "Claude Sonnet 5.5", false),
                ModelInfo("claude-haiku-5-5", "Claude Haiku 5.5", false),
                ModelInfo("claude-sonnet-4-5", "Claude Sonnet 4.5", false, "200K"),
                ModelInfo("claude-opus-4-1", "Claude Opus 4.1", false, "200K"),
                ModelInfo("claude-haiku-4-5", "Claude Haiku 4.5", false, "200K"),
                ModelInfo("claude-sonnet-4", "Claude Sonnet 4", false, "200K")
            )
        ),
        Provider(
            id = "gemini",
            name = "Google Gemini",
            description = "Free tier available, paid for Pro",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            authStyle = AuthStyle.BEARER,
            bestModelId = "gemini-3.8-flash",
            bestFreeModelId = "gemini-2.5-flash",
            keyHint = "AIza...",
            keyHelpUrl = "https://aistudio.google.com/app/apikey",
            models = listOf(
                ModelInfo("gemini-3.8-flash", "Gemini 3.8 Flash", false),
                ModelInfo("gemini-3.7-flash", "Gemini 3.7 Flash", false),
                ModelInfo("gemini-2.5-pro", "Gemini 2.5 Pro", false, "1M"),
                ModelInfo("gemini-2.5-flash", "Gemini 2.5 Flash", true, "1M"),
                ModelInfo("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite", true, "1M"),
                ModelInfo("gemini-2.0-flash", "Gemini 2.0 Flash", true, "1M")
            )
        ),
        Provider(
            id = "groq",
            name = "Groq",
            description = "Very fast inference, generous free tier",
            baseUrl = "https://api.groq.com/openai/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "llama-3.3-70b-versatile",
            bestFreeModelId = "llama-3.3-70b-versatile",
            keyHint = "gsk_...",
            keyHelpUrl = "https://console.groq.com/keys",
            models = listOf(
                ModelInfo("llama-3.3-70b-versatile", "Llama 3.3 70B", true, "128K"),
                ModelInfo("llama-3.1-8b-instant", "Llama 3.1 8B Instant", true, "128K"),
                ModelInfo("qwen-qwq-32b", "Qwen QwQ 32B", true, "128K"),
                ModelInfo("deepseek-r1-distill-llama-70b", "DeepSeek R1 Distill 70B", true, "128K"),
                ModelInfo("mixtral-8x7b-32768", "Mixtral 8x7B", true, "32K"),
                ModelInfo("moonshotai/kimi-k2-instruct", "Kimi K2", true, "128K")
            )
        ),
        Provider(
            id = "openrouter",
            name = "OpenRouter",
            description = "One key for many models — free and paid",
            baseUrl = "https://openrouter.ai/api/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "anthropic/claude-opus-5-5",
            bestFreeModelId = "deepseek/deepseek-chat-v3-0324:free",
            keyHint = "sk-or-v1-...",
            keyHelpUrl = "https://openrouter.ai/keys",
            models = listOf(
                ModelInfo("anthropic/claude-opus-5-5", "Claude Opus 5.5", false),
                ModelInfo("openai/gpt-6.2-astra", "GPT-6.2 Astra", false),
                ModelInfo("anthropic/claude-sonnet-5-5", "Claude Sonnet 5.5", false),
                ModelInfo("anthropic/claude-sonnet-4", "Claude Sonnet 4", false, "200K"),
                ModelInfo("openai/gpt-4.1", "GPT-4.1", false, "1M"),
                ModelInfo("deepseek/deepseek-chat-v3-0324", "DeepSeek V3", false, "128K"),
                ModelInfo("deepseek/deepseek-chat-v3-0324:free", "DeepSeek V3 (free)", true, "128K"),
                ModelInfo("meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B (free)", true, "128K"),
                ModelInfo("google/gemini-2.0-flash-exp:free", "Gemini 2.0 Flash (free)", true, "1M"),
                ModelInfo("qwen/qwen3-235b-a22b:free", "Qwen3 235B (free)", true, "128K")
            )
        ),
        Provider(
            id = "together",
            name = "Together AI",
            description = "Open-source models, paid per token",
            baseUrl = "https://api.together.xyz/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "deepseek-ai/DeepSeek-V3",
            keyHint = "tgp_...",
            keyHelpUrl = "https://api.together.ai/settings/api-keys",
            models = listOf(
                ModelInfo("deepseek-ai/DeepSeek-V3", "DeepSeek V3", false, "128K"),
                ModelInfo("meta-llama/Llama-3.3-70b-Instruct-Turbo", "Llama 3.3 70B Turbo", false, "128K"),
                ModelInfo("Qwen/Qwen2.5-72B-Instruct-Turbo", "Qwen 2.5 72B Turbo", false, "128K"),
                ModelInfo("mistralai/Mistral-Small-24B-Instruct-2501", "Mistral Small 24B", false, "128K")
            )
        ),
        Provider(
            id = "mistral",
            name = "Mistral AI",
            description = "Free tier for small models, paid for Large",
            baseUrl = "https://api.mistral.ai/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "mistral-large-latest",
            bestFreeModelId = "mistral-small-latest",
            keyHint = "...",
            keyHelpUrl = "https://console.mistral.ai/api-keys",
            models = listOf(
                ModelInfo("mistral-large-latest", "Mistral Large", false, "128K"),
                ModelInfo("mistral-small-latest", "Mistral Small", true, "128K"),
                ModelInfo("open-mistral-7b", "Mistral 7B (open)", true, "32K"),
                ModelInfo("codestral-latest", "Codestral", false, "256K")
            )
        ),
        Provider(
            id = "deepseek",
            name = "DeepSeek",
            description = "Very cheap paid API",
            baseUrl = "https://api.deepseek.com/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "deepseek-chat",
            keyHint = "sk-...",
            keyHelpUrl = "https://platform.deepseek.com/api_keys",
            models = listOf(
                ModelInfo("deepseek-chat", "DeepSeek Chat (V3)", false, "128K"),
                ModelInfo("deepseek-reasoner", "DeepSeek Reasoner (R1)", false, "128K")
            )
        ),
        Provider(
            id = "xai",
            name = "xAI (Grok)",
            description = "Grok models (paid)",
            baseUrl = "https://api.x.ai/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "grok-4",
            keyHint = "xai-...",
            keyHelpUrl = "https://console.x.ai",
            models = listOf(
                ModelInfo("grok-4", "Grok 4", false, "256K"),
                ModelInfo("grok-3", "Grok 3", false, "131K"),
                ModelInfo("grok-3-mini", "Grok 3 mini", false, "131K")
            )
        ),
        Provider(
            id = "cohere",
            name = "Cohere",
            description = "Free trial keys, paid plans",
            baseUrl = "https://api.cohere.ai/compatibility/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "command-r-plus",
            bestFreeModelId = "command-r7b-12b",
            keyHint = "...",
            keyHelpUrl = "https://dashboard.cohere.com/api-keys",
            models = listOf(
                ModelInfo("command-r-plus", "Command R+", false, "128K"),
                ModelInfo("command-a", "Command A", false, "256K"),
                ModelInfo("command-r7b-12b", "Command R7B 12B", true, "128K")
            )
        ),
        Provider(
            id = "huggingface",
            name = "Hugging Face",
            description = "Free inference tier for open models",
            baseUrl = "https://router.huggingface.co/v1",
            authStyle = AuthStyle.BEARER,
            bestModelId = "deepseek-ai/DeepSeek-R1",
            bestFreeModelId = "deepseek-ai/DeepSeek-R1",
            keyHint = "hf_...",
            keyHelpUrl = "https://huggingface.co/settings/tokens",
            models = listOf(
                ModelInfo("deepseek-ai/DeepSeek-R1", "DeepSeek R1", true, "128K"),
                ModelInfo("meta-llama/Llama-3.3-70B-Instruct", "Llama 3.3 70B", true, "128K"),
                ModelInfo("Qwen/Qwen2.5-72B-Instruct", "Qwen 2.5 72B", true, "128K"),
                ModelInfo("mistralai/Mistral-Small-24B-Instruct-2501", "Mistral Small 24B", true, "128K")
            )
        ),
        Provider(
            id = "ollama",
            name = "Ollama (local)",
            description = "Runs on your own device/computer — no key needed",
            baseUrl = "http://localhost:11434/v1",
            authStyle = AuthStyle.NONE,
            bestModelId = "llama3.1",
            bestFreeModelId = "llama3.1",
            keyHint = "",
            keyHelpUrl = "",
            requiresKey = false,
            isLocal = true,
            models = listOf(
                ModelInfo("llama3.1", "Llama 3.1", true, "128K"),
                ModelInfo("qwen2.5", "Qwen 2.5", true, "32K"),
                ModelInfo("mistral", "Mistral", true, "32K"),
                ModelInfo("gemma2", "Gemma 2", true, "8K"),
                ModelInfo("phi3", "Phi 3", true, "128K")
            )
        )
    )

    fun byId(id: String): Provider? = providers.firstOrNull { it.id == id }
}
