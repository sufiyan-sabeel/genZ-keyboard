package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.AiFix
import com.genz.keyboard.AiKeys
import com.genz.keyboard.AiTask
import com.genz.keyboard.LocalSpeechClean
import com.genz.keyboard.tr

/**
 * Улучшение текста после распознавания — отдельно от самого распознавания.
 *
 * Три уровня: без изменений, детерминированная чистка на телефоне (работает без ключа и без сети)
 * и ИИ. Исходный текст не теряется никогда: он всегда лежит в [EnhanceResult.original], а при сбое
 * ИИ возвращается чистка на телефоне с честным пояснением, что именно не сработало.
 */
enum class EnhanceMode(val id: String) {
    /** Как распознано, без правок. */
    ORIGINAL("original"),

    /** Чистка на телефоне: пунктуация, пробелы, повторы. Без ИИ и без сети. */
    CLEAN("clean"),

    /** ИИ: орфография, грамматика, структура предложений. */
    GRAMMAR("grammar"),

    /** ИИ: яснее и естественнее, без потери смысла. */
    NATURAL("natural");

    companion object {
        fun from(id: String?): EnhanceMode = entries.firstOrNull { it.id == id } ?: CLEAN
    }
}

enum class WritingTone(val id: String) {
    NEUTRAL("neutral"),
    CASUAL("casual"),
    FORMAL("formal"),
    PROFESSIONAL("professional"),
    FRIENDLY("friendly"),
    CONCISE("concise");

    companion object {
        fun from(id: String?): WritingTone = entries.firstOrNull { it.id == id } ?: NEUTRAL
    }
}

data class EnhanceRequest(
    val mode: EnhanceMode = EnhanceMode.CLEAN,
    val tone: WritingTone = WritingTone.NEUTRAL,
    /** Язык, на котором говорили (ISO 639-1). */
    val sourceLanguage: String = "en",
    /** Язык перевода; null — не переводить. */
    val targetLanguage: String? = null,
    /** Точная расшифровка: ни чистка, ни ИИ текст не меняют. */
    val exact: Boolean = false,
    /** Заглавные и точка в конце — «естественная» диктовка. */
    val naturalPunctuation: Boolean = true,
    /** Понимать сказанные вслух «точка», «comma», «new paragraph». */
    val spokenPunctuation: Boolean = false
) {
    val wantsTranslation: Boolean get() = !targetLanguage.isNullOrBlank() && targetLanguage != sourceLanguage
}

data class EnhanceResult(
    /** То, что вернуло распознавание. Не меняется никогда. */
    val original: String,
    /** Итоговый текст для вставки. */
    val enhanced: String,
    /** Перевод, если запрошен и получился. Показывается отдельно от [enhanced]. */
    val translated: String? = null,
    val usedAi: Boolean = false,
    /** Понятное пояснение, если ИИ не участвовал. */
    val note: String? = null,
    /** Настоящая ошибка провайдера, если она была. */
    val error: String? = null
) {
    val changed: Boolean get() = enhanced != original
}

object VoiceFlowTextEnhancer {

    /** Подпись тона для инструкции. Пустая строка у нейтрального: он ничего не меняет. */
    fun toneInstruction(tone: WritingTone): String = when (tone) {
        WritingTone.NEUTRAL -> ""
        WritingTone.CASUAL -> "Use a relaxed, friendly, conversational tone."
        WritingTone.FORMAL -> "Use a formal, respectful tone."
        WritingTone.PROFESSIONAL -> "Use a professional, polite business tone."
        WritingTone.FRIENDLY -> "Use a warm, friendly tone."
        WritingTone.CONCISE -> "Be noticeably shorter: drop filler and repetition, keep every point."
    }

    /**
     * Инструкция для модели. Собирается только из [request] — чистая функция, покрыта тестами.
     * Явно запрещает выдумывать факты и менять имена, числа и термины.
     */
    fun instructionFor(request: EnhanceRequest, vocabulary: List<String> = emptyList()): String {
        val base = when (request.mode) {
            EnhanceMode.ORIGINAL, EnhanceMode.CLEAN -> ""
            EnhanceMode.GRAMMAR ->
                "Correct spelling, grammar and sentence structure of the dictated text. " +
                    "Do not add or remove information."
            EnhanceMode.NATURAL ->
                "Rewrite the dictated text so it reads clearly and naturally, as if written by hand. " +
                    "Remove filler words and false starts. Do not add or remove information."
        }
        val tone = toneInstruction(request.tone)
        val vocab = VoiceFlowVocabulary.instruction(vocabulary)
        return listOf(base, tone, vocab).filter { it.isNotBlank() }.joinToString(" ")
    }

    fun translationInstruction(targetLanguage: String): String =
        "Translate the dictated text into $targetLanguage. " +
            "Output only the translation, with no explanations and no quotes."

    /**
     * Ответ модели приводится к чистому тексту: снимаются кавычки, блоки кода и вводные фразы
     * вроде «Here is the corrected text:». Модель не должна добавлять пояснения в текст.
     */
    fun sanitize(raw: String): String {
        var t = raw.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```").substringAfter('\n', "").trimEnd()
            if (t.endsWith("```")) t = t.dropLast(3).trimEnd()
        }
        // вводная строка перед текстом
        val lines = t.lines()
        if (lines.size > 1) {
            val first = lines.first().trim()
            val looksLikePreamble = first.endsWith(":") &&
                first.length < 80 &&
                !first.contains(". ") &&
                Regex("(?i)(here is|here's|sure|corrected|translation|translated|result)").containsMatchIn(first)
            if (looksLikePreamble) t = lines.drop(1).joinToString("\n").trim()
        }
        // кавычки вокруг всего текста
        if (t.length > 1) {
            val pairs = listOf('"' to '"', '«' to '»', '“' to '”')
            pairs.forEach { (open, close) ->
                if (t.first() == open && t.last() == close) t = t.substring(1, t.length - 1).trim()
            }
        }
        return t
    }

    /** Нужен ли ИИ для этого запроса. */
    fun needsAi(request: EnhanceRequest): Boolean =
        request.mode == EnhanceMode.GRAMMAR || request.mode == EnhanceMode.NATURAL || request.wantsTranslation

    /**
     * Основная операция.
     *
     * [aiCall] — точка подключения провайдера; по умолчанию это существующий [AiFix]. В тестах
     * подменяется, поэтому маршрутизация проверяется без сети.
     */
    suspend fun enhance(
        context: Context,
        raw: String,
        request: EnhanceRequest,
        keys: AiKeys,
        aiCall: (suspend (instruction: String, text: String) -> Result<String>)? = null
    ): EnhanceResult {
        val call: suspend (String, String) -> Result<String> = aiCall ?: { instruction, input ->
            AiFix.run(context, input, keys, request.sourceLanguage, AiTask.CUSTOM, instruction)
                .map { it.first }
        }
        return enhanceCore(
            raw, request, AiFix.hasLlm(keys), call,
            vocabulary = VoiceFlowVocabulary.load(context)
        )
    }

    /**
     * Вся логика без Android: сюда приходит уже готовый вызов провайдера и признак наличия ключа.
     * Именно это покрыто юнит-тестами.
     */
    suspend fun enhanceCore(
        raw: String,
        request: EnhanceRequest,
        hasLlm: Boolean,
        aiCall: suspend (instruction: String, text: String) -> Result<String>,
        vocabulary: List<String> = emptyList()
    ): EnhanceResult {
        val text = raw.trim()
        if (text.isEmpty()) {
            return EnhanceResult(original = raw, enhanced = raw, note = tr("Ничего не распознано"))
        }

        // Точная расшифровка: ни чистка, ни ИИ текст не меняют — слово в слово, как распознано.
        val local = if (request.exact) text
        else NaturalDictation.apply(
            LocalSpeechClean.clean(text, request.sourceLanguage).ifBlank { text },
            request.sourceLanguage,
            NaturalDictation.Options(
                fillers = true,
                autoPunctuation = request.naturalPunctuation,
                spokenSymbols = request.spokenPunctuation
            )
        ).ifBlank { text }

        if (request.exact && !request.wantsTranslation) {
            return EnhanceResult(original = text, enhanced = text)
        }
        if (request.mode == EnhanceMode.ORIGINAL && !request.wantsTranslation) {
            return EnhanceResult(original = text, enhanced = text)
        }
        if (request.mode == EnhanceMode.CLEAN && !request.wantsTranslation) {
            return EnhanceResult(original = text, enhanced = local)
        }

        if (!hasLlm) {
            return EnhanceResult(
                original = text,
                enhanced = local,
                usedAi = false,
                note = tr("Ключ ИИ не задан — почистил без ИИ")
            )
        }

        var enhanced = local
        var usedAi = false
        var error: String? = null

        val instruction = if (request.exact) "" else instructionFor(request, vocabulary)
        if (instruction.isNotBlank()) {
            val out = aiCall(instruction, local)
            val clean = out.getOrNull()?.let { sanitize(it) }
            if (!clean.isNullOrBlank()) {
                enhanced = clean
                usedAi = true
            } else {
                error = out.exceptionOrNull()?.message ?: tr("ИИ не ответил — почистил без ИИ")
            }
        }

        var translated: String? = null
        val target = request.targetLanguage
        if (request.wantsTranslation && target != null) {
            val out = aiCall(translationInstruction(languageName(target)), enhanced)
            val clean = out.getOrNull()?.let { sanitize(it) }
            if (!clean.isNullOrBlank()) {
                translated = clean
                usedAi = true
            } else if (error == null) {
                error = out.exceptionOrNull()?.message ?: tr("Перевод не получился")
            }
        }

        return EnhanceResult(
            original = text,
            enhanced = enhanced.ifBlank { text },
            translated = translated,
            usedAi = usedAi,
            note = if (!usedAi) tr("ИИ не ответил — почистил без ИИ") else null,
            error = error
        )
    }

    /** Название языка для инструкции: модель лучше понимает «Hindi», чем «hi». */
    fun languageName(code: String): String = when (code.substringBefore('-').lowercase()) {
        "en" -> "English"
        "hi" -> "Hindi"
        "kn" -> "Kannada"
        "es" -> "Spanish"
        "de" -> "German"
        "fr" -> "French"
        "ru" -> "Russian"
        "uk" -> "Ukrainian"
        "tr" -> "Turkish"
        "pt" -> "Portuguese"
        "ar" -> "Arabic"
        "ja" -> "Japanese"
        "zh" -> "Chinese"
        else -> code
    }
}
