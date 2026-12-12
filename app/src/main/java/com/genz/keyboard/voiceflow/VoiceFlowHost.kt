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

    fun attach(controller: VoiceFlowController) {
        this.controller = controller
    }

    fun detach(controller: VoiceFlowController) {
        if (this.controller === controller) this.controller = null
    }
}
