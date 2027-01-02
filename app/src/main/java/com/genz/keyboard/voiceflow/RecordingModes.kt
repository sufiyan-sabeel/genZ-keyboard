package com.genz.keyboard.voiceflow

/**
 * Способы записи в VoiceFlow.
 *
 * TAP — нажал и отпустил: запись идёт до второго нажатия (как было).
 * HOLD — держишь кнопку, говоришь, отпустил — запись закончилась.
 * LOCK — нажал и записал; запись не прерывается, пока не нажмёшь «Готово» или не заблокируешь/разблокируешь.
 */
enum class RecordingMode(val id: String) {
    TAP("tap"),
    HOLD("hold"),
    LOCK("lock");

    companion object {
        fun from(id: String?): RecordingMode = entries.firstOrNull { it.id == id } ?: TAP
    }
}

/**
 * Что делать по жесту. Чистая логика без Android — поэтому проверяется тестами:
 * именно здесь легко случайно записать «дважды» или не остановиться вовсе.
 */
object RecordingGesture {

    enum class Action { START, STOP, PAUSE, RESUME, NONE }

    /** Нажатие на микрофон. */
    fun onPress(mode: RecordingMode, recording: Boolean, paused: Boolean): Action = when {
        recording && paused -> Action.RESUME
        recording -> Action.STOP
        else -> Action.START
    }

    /** Отпускание. В режиме удержания — конец записи; в остальных ничего не меняет. */
    fun onRelease(mode: RecordingMode, recording: Boolean): Action =
        if (mode == RecordingMode.HOLD && recording) Action.STOP else Action.NONE

    /** Нажатие в режиме удержания: запись начинается сразу при касании. */
    fun onHoldStart(mode: RecordingMode, recording: Boolean): Action =
        if (mode == RecordingMode.HOLD && !recording) Action.START else Action.NONE
}
