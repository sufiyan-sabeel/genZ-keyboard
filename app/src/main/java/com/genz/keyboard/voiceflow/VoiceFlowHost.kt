package com.genz.keyboard.voiceflow

/**
 * Точка встречи клавиатуры и голосовой панели.
 *
 * Панель — обычная composable-функция внутри клавиатуры, а контроллер живёт в сервисе. Пробрасывать
 * контроллер через пять слоёв параметров ради одной панели смысла нет, поэтому сервис кладёт его сюда.
 */
object VoiceFlowHost {

    @Volatile
    var controller: VoiceFlowController? = null
        private set

    /**
     * Куда вставлять текст. Сервис клавиатуры перепривязывает это при каждом старте: контроллер
     * переживает перезапуск сервиса, и захваченная им лямбда указывала бы на мёртвый InputConnection —
     * распознавание работало бы, а вставка молча ничего не делала.
     */
    @Volatile
    private var inserter: ((String) -> Boolean)? = null

    @Volatile
    private var commander: ((VoiceCommands.Action) -> Unit)? = null

    fun bind(insert: (String) -> Boolean, command: (VoiceCommands.Action) -> Unit) {
        inserter = insert
        commander = command
    }

    fun unbind() {
        inserter = null
        commander = null
        selector = null
        replacer = null
    }

    /** true — текст действительно попал в поле. */
    fun insert(text: String): Boolean = inserter?.invoke(text) ?: false

    fun command(action: VoiceCommands.Action) {
        commander?.invoke(action)
    }

    /** Есть ли живое поле ввода прямо сейчас. */
    fun canInsert(): Boolean = inserter != null

    /** Выделенный текст в поле — для голосовой правки. Пустая строка, если ничего не выделено. */
    @Volatile
    private var selector: (() -> String)? = null

    /** Заменить выделение. true — текст действительно заменился. */
    @Volatile
    private var replacer: ((String) -> Boolean)? = null

    fun bindSelection(select: () -> String, replace: (String) -> Boolean) {
        selector = select
        replacer = replace
    }

    fun selection(): String = selector?.invoke().orEmpty()

    fun replaceSelection(text: String): Boolean = replacer?.invoke(text) ?: false

    fun attach(controller: VoiceFlowController) {
        this.controller = controller
    }

    fun detach(controller: VoiceFlowController) {
        if (this.controller === controller) this.controller = null
    }
}
