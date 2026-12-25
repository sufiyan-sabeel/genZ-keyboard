package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.tr

/**
 * Пользовательский словарь VoiceFlow — по мотивам Notype.
 *
 * Слова попадают только в инструкцию для ИИ: «пиши эти термины именно так». Сам словарь никогда
 * не добавляет в текст ничего, чего человек не говорил — иначе расшифровка переставала бы быть
 * расшифровкой.
 */
object VoiceFlowVocabulary {

    private const val FILE = "voiceflow-vocabulary.txt"
    private const val MAX_WORDS = 400
    private const val MAX_WORD_LENGTH = 64

    /** Одно слово или короткая фраза; пустые и слишком длинные отбрасываются. */
    fun normalize(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

    fun isValid(word: String): Boolean {
        val w = normalize(word)
        return w.isNotEmpty() && w.length <= MAX_WORD_LENGTH && w.any { it.isLetterOrDigit() }
    }

    /** Разбор текста: по одному слову на строку, `#` — комментарий, дубликаты убираются. */
    fun parse(text: String): List<String> {
        // дубликаты сравниваем без учёта регистра, но сохраняем первое написание
        val seen = LinkedHashMap<String, String>()
        text.lineSequence().forEach { line ->
            val cut = line.substringBefore('#').trim()
            if (isValid(cut)) {
                val w = normalize(cut)
                seen.putIfAbsent(w.lowercase(), w)
            }
        }
        return seen.values.take(MAX_WORDS).toList()
    }

    fun format(words: List<String>): String = words.filter(::isValid).map(::normalize).distinct().joinToString("\n")

    fun load(context: Context): List<String> {
        val f = java.io.File(context.filesDir, FILE)
        if (!f.isFile) return emptyList()
        return runCatching { parse(f.readText()) }.getOrDefault(emptyList())
    }

    fun save(context: Context, words: List<String>) {
        runCatching {
            java.io.File(context.filesDir, FILE).writeText(format(words))
        }
    }

    fun add(context: Context, word: String): List<String> {
        val current = load(context).toMutableList()
        val w = normalize(word)
        if (isValid(w) && current.none { it.equals(w, ignoreCase = true) }) {
            current.add(w)
            if (current.size > MAX_WORDS) current.removeAt(0)
            save(context, current)
        }
        return current
    }

    fun remove(context: Context, word: String): List<String> {
        val next = load(context).filterNot { it.equals(normalize(word), ignoreCase = true) }
        save(context, next)
        return next
    }

    /**
     * Инструкция для модели. Пустая строка, если словаря нет — тогда в промпт ничего не добавляется.
     * Формулировка как у Notype: это приоритетные написания, а не текст для вставки.
     */
    fun instruction(words: List<String>): String {
        val clean = words.map(::normalize).filter(::isValid).distinct().take(60)
        if (clean.isEmpty()) return ""
        return "Treat these words as high-priority terms and use exactly these spellings when they " +
            "occur in the speech. Do not insert a term that was not spoken.\n" + clean.joinToString(", ")
    }

    /** Слова, которые реально стоит показывать в подсказке настроек. */
    fun summary(words: List<String>): String =
        if (words.isEmpty()) tr("Словарь пуст") else tr("Слов: {0}", words.size)
}
