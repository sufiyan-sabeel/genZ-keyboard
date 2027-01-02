package com.genz.keyboard.voiceflow

import android.content.Context

/** Чем распознавать речь. */
enum class VoiceEngineKind(val id: String) {
    /** Авто: первый готовый локальный движок с установленной моделью и достаточной памятью. */
    AUTO("auto"),

    /** Системная служба распознавания (SpeechRecognizer): локально или в облаке — решает телефон. */
    SYSTEM("system"),

    /** whisper.cpp на телефоне: работает без интернета, нужна скачанная модель. */
    LOCAL("local"),

    /** sherpa-onnx на телефоне (движок из Phone Whisper): тоже без интернета. */
    SHERPA("sherpa"),

    /** TinyASR (Rust, C API через JNI): локально, живая расшифровка. */
    TINYASR("tinyasr"),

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
    /** Главный выключатель: снят — в клавиатуре остаётся прежний системный голосовой ввод. */
    val enabled: Boolean = true,
    val engine: VoiceEngineKind = VoiceEngineKind.SYSTEM,
    /** "" — язык клавиатуры; иначе тег BCP-47 ("ru-RU", "en-US"). */
    val languageTag: String = "",
    /** id модели из [WhisperModelManager.CATALOG]. */
    val modelId: String = "tiny",
    /** id модели из [SherpaModelManager.CATALOG]. */
    val sherpaModelId: String = "moonshine-tiny",
    /** Что делать с распознанным текстом: без правок, чистка, ИИ-грамматика, ИИ-естественность. */
    val enhanceMode: String = EnhanceMode.CLEAN.id,
    /** Тон письма для ИИ. */
    val tone: String = WritingTone.NEUTRAL.id,
    /** Язык перевода, пусто — не переводить. */
    val translateTo: String = "",
    /** Точная расшифровка: слово в слово, без чистки и без ИИ. */
    val exactWording: Boolean = false,
    /** Естественная диктовка: заглавные в начале предложений и точка в конце. */
    val naturalPunctuation: Boolean = true,
    /** Как ведёт себя кнопка микрофона: нажал-отпустил, держать или запись с замком. */
    val recordingMode: String = RecordingMode.TAP.id,
    /** Пресет «Rambler»: естественная диктовка поверх существующих настроек. */
    val ramblerMode: Boolean = false,
    /** Понимать сказанные вслух «точка», «comma», «new paragraph». */
    val spokenPunctuation: Boolean = false,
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

/**
 * Формат хранения истории расшифровок: одна запись — одна строка base64.
 * Так перевод строки внутри расшифровки не ломает файл, и разбор можно покрыть тестом
 * без Android (java.util.Base64 доступен с API 26).
 */
object VoiceHistoryCodec {

    const val MAX = 20

    fun encode(items: List<String>): String = items
        .filter { it.isNotBlank() }
        .joinToString("\n") { java.util.Base64.getEncoder().encodeToString(it.toByteArray(Charsets.UTF_8)) }

    fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            if (line.isBlank()) null else runCatching {
                String(java.util.Base64.getDecoder().decode(line), Charsets.UTF_8)
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    /** Новые записи первыми, без повторов, не больше [max]. */
    fun add(existing: List<String>, text: String, max: Int = MAX): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return existing.take(max)
        return (listOf(clean) + existing.filter { it.isNotBlank() && it != clean }).take(max)
    }
}

object VoiceFlowPrefs {
    private const val FILE = "genz_voiceflow"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Показали ли уже вводный экран «Говорите как обычно». */
    fun onboardingSeen(context: Context): Boolean = prefs(context).getBoolean("onboarding_seen", false)

    fun markOnboardingSeen(context: Context) {
        prefs(context).edit().putBoolean("onboarding_seen", true).apply()
    }

    fun read(context: Context): VoiceFlowConfig {
        val p = prefs(context)
        return VoiceFlowConfig(
            enabled = p.getBoolean("enabled", true),
            engine = VoiceEngineKind.from(p.getString("engine", null)),
            languageTag = p.getString("language", "") ?: "",
            modelId = p.getString("model", "tiny") ?: "tiny",
            sherpaModelId = p.getString("sherpa_model", "moonshine-tiny") ?: "moonshine-tiny",
            enhanceMode = p.getString("enhance_mode", EnhanceMode.CLEAN.id) ?: EnhanceMode.CLEAN.id,
            tone = p.getString("tone", WritingTone.NEUTRAL.id) ?: WritingTone.NEUTRAL.id,
            translateTo = p.getString("translate_to", "") ?: "",
            exactWording = p.getBoolean("exact_wording", false),
            naturalPunctuation = p.getBoolean("natural_punctuation", true),
            recordingMode = p.getString("recording_mode", RecordingMode.TAP.id) ?: RecordingMode.TAP.id,
            ramblerMode = p.getBoolean("rambler_mode", false),
            spokenPunctuation = p.getBoolean("spoken_punctuation", false),
            cleanup = CleanupMode.from(p.getString("cleanup", null)),
            commands = p.getBoolean("commands", true),
            keepHistory = p.getBoolean("history", false),
            cloudBaseUrl = p.getString("cloud_url", "") ?: "",
            cloudModel = p.getString("cloud_model", "whisper-1") ?: "whisper-1"
        )
    }

    fun write(context: Context, cfg: VoiceFlowConfig) {
        prefs(context).edit()
            .putBoolean("enabled", cfg.enabled)
            .putString("engine", cfg.engine.id)
            .putString("language", cfg.languageTag)
            .putString("model", cfg.modelId)
            .putString("sherpa_model", cfg.sherpaModelId)
            .putString("enhance_mode", cfg.enhanceMode)
            .putString("tone", cfg.tone)
            .putString("translate_to", cfg.translateTo)
            .putBoolean("exact_wording", cfg.exactWording)
            .putBoolean("natural_punctuation", cfg.naturalPunctuation)
            .putString("recording_mode", cfg.recordingMode)
            .putBoolean("rambler_mode", cfg.ramblerMode)
            .putBoolean("spoken_punctuation", cfg.spokenPunctuation)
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

    /** Последние расшифровки, новые первыми. Пусто — истории нет или она выключена. */
    fun history(context: Context): List<String> =
        VoiceHistoryCodec.decode(prefs(context).getString(HISTORY_KEY, null))

    fun addHistory(context: Context, text: String) {
        val next = VoiceHistoryCodec.add(history(context), text)
        prefs(context).edit().putString(HISTORY_KEY, VoiceHistoryCodec.encode(next)).apply()
    }

    fun clearHistory(context: Context) {
        prefs(context).edit().remove(HISTORY_KEY).apply()
    }

    // --- черновик экрана результата: переживает закрытие панели и перезапуск клавиатуры ---

    private const val DRAFT_TEXT = "draft_text"
    private const val DRAFT_ORIGINAL = "draft_original"
    private const val DRAFT_CLEANED = "draft_cleaned"

    data class Draft(val text: String, val original: String, val cleaned: String)

    fun saveDraft(context: Context, draft: Draft) {
        prefs(context).edit()
            .putString(DRAFT_TEXT, draft.text)
            .putString(DRAFT_ORIGINAL, draft.original)
            .putString(DRAFT_CLEANED, draft.cleaned)
            .apply()
    }

    fun readDraft(context: Context): Draft? {
        val p = prefs(context)
        val text = p.getString(DRAFT_TEXT, null) ?: return null
        if (text.isBlank()) return null
        return Draft(
            text = text,
            original = p.getString(DRAFT_ORIGINAL, "") ?: "",
            cleaned = p.getString(DRAFT_CLEANED, "") ?: ""
        )
    }

    fun clearDraft(context: Context) {
        prefs(context).edit()
            .remove(DRAFT_TEXT)
            .remove(DRAFT_ORIGINAL)
            .remove(DRAFT_CLEANED)
            .apply()
    }
}
