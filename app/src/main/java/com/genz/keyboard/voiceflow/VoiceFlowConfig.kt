package com.genz.keyboard.voiceflow

import android.content.Context

/** Чем распознавать речь. */
enum class VoiceEngineKind(val id: String) {
    /** Системная служба распознавания (SpeechRecognizer): локально или в облаке — решает телефон. */
    SYSTEM("system"),

    /** whisper.cpp на телефоне: работает без интернета, нужна скачанная модель. */
    LOCAL("local"),

    /** Любой сервис с API как у OpenAI (`/audio/transcriptions`), ключ пользователя. */
    CLOUD("cloud");

    companion object {
        fun from(id: String?): VoiceEngineKind = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/** Что делать с распознанным текстом перед вставкой. */
enum class CleanupMode(val id: String) {
    OFF("off"),

    /** Без сети и без ключа: слова-паразиты, повторы, пробелы, заглавная буква. */
    LOCAL("local"),

    /** ИИ по ключу из настроек (Gemini, Claude, OpenAI, Groq, свой сервис). */
    AI("ai");

    companion object {
        fun from(id: String?): CleanupMode = entries.firstOrNull { it.id == id } ?: LOCAL
    }
}

/**
 * Настройки VoiceFlow. Лежат в отдельном файле настроек, чтобы не трогать общий KeyboardSettings:
 * голосовые настройки читаются только при открытии голосовой панели.
 */
data class VoiceFlowConfig(
    val engine: VoiceEngineKind = VoiceEngineKind.SYSTEM,
    /** "" — язык клавиатуры; иначе тег BCP-47 ("ru-RU", "en-US"). */
    val languageTag: String = "",
    /** id модели из [WhisperModelManager.CATALOG]. */
    val modelId: String = "tiny",
    val cleanup: CleanupMode = CleanupMode.LOCAL,
    /** Голосовые команды («новая строка», «точка») — по умолчанию включены. */
    val commands: Boolean = true,
    /** Хранить последнюю расшифровку в настройках, чтобы её можно было вернуть. */
    val keepHistory: Boolean = false,
    /** Свой адрес API для облачного распознавания; пусто — адрес выбранного ИИ-сервиса. */
    val cloudBaseUrl: String = "",
    /** Имя модели распознавания, например whisper-1. */
    val cloudModel: String = "whisper-1"
)

object VoiceFlowPrefs {
    private const val FILE = "genz_voiceflow"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(context: Context): VoiceFlowConfig {
        val p = prefs(context)
        return VoiceFlowConfig(
            engine = VoiceEngineKind.from(p.getString("engine", null)),
            languageTag = p.getString("language", "") ?: "",
            modelId = p.getString("model", "tiny") ?: "tiny",
            cleanup = CleanupMode.from(p.getString("cleanup", null)),
            commands = p.getBoolean("commands", true),
            keepHistory = p.getBoolean("history", false),
            cloudBaseUrl = p.getString("cloud_url", "") ?: "",
            cloudModel = p.getString("cloud_model", "whisper-1") ?: "whisper-1"
        )
    }

    fun write(context: Context, cfg: VoiceFlowConfig) {
        prefs(context).edit()
            .putString("engine", cfg.engine.id)
            .putString("language", cfg.languageTag)
            .putString("model", cfg.modelId)
            .putString("cleanup", cfg.cleanup.id)
            .putBoolean("commands", cfg.commands)
            .putBoolean("history", cfg.keepHistory)
            .putString("cloud_url", cfg.cloudBaseUrl)
            .putString("cloud_model", cfg.cloudModel)
            .apply()
    }

    fun update(context: Context, block: (VoiceFlowConfig) -> VoiceFlowConfig): VoiceFlowConfig {
        val next = block(read(context))
        write(context, next)
        return next
    }

    // --- история расшифровок (только при включённом «Помнить последнюю расшифровку») ---

    private const val HISTORY_KEY = "history"
    private const val HISTORY_MAX = 20

    /** Последние расшифровки, новые первыми. Пусто — истории нет или она выключена. */
    fun history(context: Context): List<String> {
        val raw = prefs(context).getString(HISTORY_KEY, null) ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                array.optString(i).takeIf { it.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun addHistory(context: Context, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val next = (listOf(clean) + history(context)).distinct().take(HISTORY_MAX)
        prefs(context).edit().putString(HISTORY_KEY, org.json.JSONArray(next).toString()).apply()
    }

    fun clearHistory(context: Context) {
        prefs(context).edit().remove(HISTORY_KEY).apply()
    }
}
