package com.genz.keyboard.voiceflow

/**
 * Голосовые команды в конце фразы.
 *
 * Главная опасность здесь — принять за команду обычную речь, поэтому команда срабатывает только когда она
 * стоит отдельным куском: либо это вся фраза целиком, либо последний кусок после запятой или точки.
 * «Поставь точку в конце» командой не считается, «записал, новая строка» — считается.
 */
object VoiceCommands {

    enum class Action(val id: String) {
        NEW_LINE("new_line"),
        NEW_PARAGRAPH("new_paragraph"),
        PERIOD("period"),
        COMMA("comma"),
        QUESTION("question"),
        EXCLAMATION("exclamation"),
        DELETE_SENTENCE("delete_sentence"),
        DELETE_WORD("delete_word"),
        SELECT_ALL("select_all"),
        UNDO("undo"),
        CLEAR("clear")
    }

    data class Result(val text: String, val action: Action?)

    private val PHRASES: Map<String, Action> = buildMap {
        fun add(action: Action, vararg phrases: String) = phrases.forEach { put(it, action) }
        add(Action.NEW_LINE, "новая строка", "с новой строки", "новую строку", "new line")
        add(Action.NEW_PARAGRAPH, "новый абзац", "с нового абзаца", "новый параграф", "new paragraph")
        add(Action.PERIOD, "точка", "точку", "full stop", "period")
        add(Action.COMMA, "запятая", "запятую", "comma")
        add(Action.QUESTION, "вопросительный знак", "вопрос", "question mark")
        add(Action.EXCLAMATION, "восклицательный знак", "exclamation mark", "exclamation")
        add(Action.DELETE_SENTENCE, "удали предложение", "удалить предложение", "delete sentence")
        add(Action.DELETE_WORD, "удали слово", "удалить слово", "delete word")
        add(Action.SELECT_ALL, "выдели всё", "выделить все", "выдели все", "select all")
        add(Action.UNDO, "отмени", "отменить", "undo")
        add(Action.CLEAR, "очисти", "удали всё", "удалить все", "clear", "clear all")
    }

    /** Пунктуация, которую распознавание дописывает само, — её не считаем частью команды. */
    private fun normalize(raw: String): String =
        raw.lowercase()
            .replace(Regex("[\\s]+"), " ")
            .trim()
            .trim('.', ',', '!', '?', ';', ':', '…', ' ')

    private fun match(clause: String): Action? = PHRASES[normalize(clause)]

    fun detect(text: String, enabled: Boolean): Result {
        if (!enabled) return Result(text, null)
        // знаки в конце распознавание ставит само («…, точка.») — на разбор команды они не влияют
        val analysis = text.trim().trimEnd('.', ',', '!', '?', ';', ':', '…', ' ')
        if (analysis.isEmpty()) return Result(text, null)

        // вся фраза — команда
        match(analysis)?.let { return Result("", it) }

        // последний кусок после запятой или точки
        val cut = maxOf(analysis.lastIndexOf(','), analysis.lastIndexOf('.'), analysis.lastIndexOf('!'), analysis.lastIndexOf('?'))
        if (cut > 0 && cut < analysis.length - 1) {
            val tail = analysis.substring(cut + 1)
            val action = match(tail) ?: return Result(text, null)
            val head = analysis.substring(0, cut).trimEnd()
            return Result(head, action)
        }
        return Result(text, null)
    }

    /** Что вставить в поле для простой команды пунктуации; null — команда не про текст. */
    fun insertFor(action: Action): String? = when (action) {
        Action.NEW_LINE -> "\n"
        Action.NEW_PARAGRAPH -> "\n\n"
        Action.PERIOD -> "."
        Action.COMMA -> ","
        Action.QUESTION -> "?"
        Action.EXCLAMATION -> "!"
        else -> null
    }
}
