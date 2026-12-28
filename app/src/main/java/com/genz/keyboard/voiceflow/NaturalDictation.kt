package com.genz.keyboard.voiceflow

/**
 * Естественная диктовка — идеи из PixelBoard (Gemini Rambler), пересказанные для офлайна.
 *
 * Ничего не придумывает и не меняет смысл: убирает слова-паразиты, заикания и повторы, понимает
 * сказанные вслух знаки препинания и «отмени», расставляет заглавные и абзацы. Всё чистая функция
 * от строки — проверяется тестами без Android и без сети.
 */
object NaturalDictation {

    data class Options(
        /** Убирать «эм», «uh», «you know» и повторы слов. */
        val fillers: Boolean = true,
        /** Заглавная в начале предложения и точка в конце. */
        val autoPunctuation: Boolean = true,
        /**
         * Понимать сказанные вслух «точка», «comma», «new paragraph».
         * По умолчанию выключено: «the period is long» — это обычные слова, а не знак.
         */
        val spokenSymbols: Boolean = false
    )

    private val RU_FILLERS = listOf(
        "э+м*", "э-э+", "м+м*", "а+м+", "х+м+", "ну+", "типа", "как бы", "это самое",
        "так сказать", "короче", "в общем-то", "собственно"
    )
    private val EN_FILLERS = listOf(
        "u+m+", "u+h+m*", "e+r+m*", "a+h+", "h+m+", "you know", "i mean", "sort of", "kind of"
    )

    /** Сказанные вслух знаки. Порядок важен: длинные сочетания проверяются раньше коротких. */
    private val SPOKEN = listOf(
        "new paragraph" to "\n\n", "новая строка" to "\n\n", "новый абзац" to "\n\n", "абзац" to "\n\n",
        "question mark" to "?", "вопросительный знак" to "?",
        "exclamation mark" to "!", "восклицательный знак" to "!",
        "full stop" to ".", "period" to ".", "точка" to ".",
        "comma" to ",", "запятая" to ","
    )

    /**
     * «… No, actually, …» — человек поправил себя. Всё до маркера — оговорка, её место в корзине.
     * Маркер ищется только в начале предложения, иначе «actually» посреди фразы ломало бы текст.
     */
    private val SELF_CORRECTION = listOf(
        "no, actually,", "no actually", "no, i meant", "no i meant", "sorry, i meant", "sorry i meant",
        "нет, точнее", "нет точнее", "вернее,", "точнее,", "то есть,", "прости, я имел в виду"
    )

    /** «отмени это» / «scratch that» убирает предыдущее предложение. */
    private val UNDO = listOf("scratch that", "delete that", "отмени это", "удали это")

    private fun fillersFor(lang: String): List<String> = when (lang) {
        "ru", "uk", "be" -> RU_FILLERS
        "en" -> EN_FILLERS
        else -> emptyList()
    }

    fun apply(text: String, lang: String, options: Options = Options()): String {
        var t = text.trim()
        if (t.isEmpty()) return t

        if (options.spokenSymbols) t = spokenSymbols(t)
        if (options.fillers) t = dropFillers(t, lang)
        t = applyUndo(t)
        if (options.fillers) t = applySelfCorrection(t)

        t = t.replace(Regex("[\\t ]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .replace(Regex(" +([,.!?;:])"), "$1")
            .trim()

        if (options.autoPunctuation) {
            t = capitalizeSentences(t)
            t = ensureEndPunctuation(t)
        }
        return t
    }

    private fun dropFillers(text: String, lang: String): String {
        var t = text
        for (f in fillersFor(lang)) {
            t = Regex("(?<![\\p{L}\\p{N}-])$f(?![\\p{L}\\p{N}-])\\s*,?", RegexOption.IGNORE_CASE)
                .replace(t, " ")
        }
        // только пробелы и табы: перевод строки — это абзац, его терять нельзя
        return dropRepeats(t).replace(Regex("[\\t ]+"), " ")
    }

    /**
     * «я я пошёл» → «я пошёл»; «go to the shop go to the shop» → «go to the shop».
     * Ищем самый длинный повтор подряд и убираем вторую копию. Числа не трогаем.
     */
    fun dropRepeats(text: String): String {
        val w = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
        fun key(s: String) = s.trim(',', '.', '!', '?', ';', ':', '\n').lowercase()
        var i = 0
        while (i < w.size) {
            var removed = false
            val maxLen = (w.size - i) / 2
            for (n in maxLen downTo 1) {
                val first = (0 until n).map { key(w[i + it]) }
                if (first.any { it.isEmpty() }) continue
                val second = (0 until n).map { key(w[i + n + it]) }
                if (first != second) continue
                // одинаковые числа — это число, а не заикание: «9 9 9» остаётся
                if (first.all { it.all { c -> c.isDigit() } }) continue
                repeat(n) { w.removeAt(i + n) }
                removed = true
                break
            }
            if (!removed) i++
        }
        return w.joinToString(" ")
    }

    /** «привет точка как дела вопросительный знак» → «привет. как дела?» */
    private fun spokenSymbols(text: String): String {
        var t = text
        for ((word, symbol) in SPOKEN) {
            val re = Regex("(?<![\\p{L}])${Regex.escape(word)}(?![\\p{L}])", RegexOption.IGNORE_CASE)
            t = re.replace(t) { m ->
                // «абзац» в начале фразы — это просьба начать новый абзац, а не слово
                if (symbol == "\n\n") " $symbol " else symbol
            }
        }
        return t
    }

    /** «…фраза. отмени это» → «…». Если до «отмени» ничего нет — остаётся пусто. */
    private fun applyUndo(text: String): String {
        var t = text
        for (u in UNDO) {
            val re = Regex("(?<![\\p{L}])${Regex.escape(u)}(?![\\p{L}])[.!?]?", RegexOption.IGNORE_CASE)
            val m = re.find(t) ?: continue
            val before = t.substring(0, m.range.first).trimEnd()
            val after = t.substring(m.range.last + 1).trimStart()
            val cut = before.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'))
            val kept = if (cut >= 0) before.substring(0, cut + 1).trimEnd() else ""
            t = listOf(kept, after).filter { it.isNotBlank() }.joinToString(" ")
        }
        return t
    }

    /**
     * «Go to school tomorrow. No, actually, go on Monday.» → «go on Monday.»
     * Работает только когда маркер стоит в начале предложения — иначе это обычное слово.
     */
    fun applySelfCorrection(text: String): String {
        var best = -1
        for (m in SELF_CORRECTION) {
            val re = Regex("(?:^|[.!?]\\s+)" + Regex.escape(m) + "\\s*", RegexOption.IGNORE_CASE)
            val hit = re.findFirst(text) ?: continue
            val cut = hit.range.last + 1
            if (cut in 1 until text.length && cut > best) best = cut
        }
        if (best <= 0) return text
        val kept = text.substring(best).trimStart(' ', ',', '.')
        // если после маркера ничего нет — оставляем как было: лучше ничего не потерять
        return kept.ifBlank { text }
    }

    private fun capitalizeSentences(text: String): String {
        val sb = StringBuilder(text.length)
        var start = true
        for (c in text) {
            if (start && c.isLetter()) {
                sb.append(c.uppercaseChar()); start = false; continue
            }
            sb.append(c)
            if (c == '.' || c == '!' || c == '?' || c == '\n') start = true
            else if (!c.isWhitespace()) start = false
        }
        return sb.toString()
    }

    /** В конце фразы должна стоять точка: «привет как дела» → «привет как дела.». */
    fun ensureEndPunctuation(text: String): String {
        val t = text.trimEnd()
        if (t.isEmpty()) return t
        val last = t.last()
        if (last == '.' || last == '!' || last == '?' || last == '…' || last == ':' || last == ';') return t
        return "$t."
    }
}
