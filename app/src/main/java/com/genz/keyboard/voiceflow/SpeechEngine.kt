package com.genz.keyboard.voiceflow

/**
 * Один движок распознавания. Движки не знают про клавиатуру и Compose: им дают готовый звук,
 * они возвращают текст или ошибку. Это позволяет менять движок в настройках, не трогая UI.
 */
interface SpeechEngine {

    val id: String

    /** Короткое имя для экрана: «На телефоне (whisper.cpp)», «OpenAI» и т. п. */
    val title: String

    /** true — звук не покидает телефон. */
    val isLocal: Boolean

    /** true — без интернета не заработает (для честной надписи на экране). */
    val requiresNetwork: Boolean

    /** Готов ли движок прямо сейчас (модель скачана, ключ есть, библиотека загрузилась). */
    fun ready(): Boolean

    /** Почему не готов — текст для пользователя; null, если готов. */
    fun notReadyReason(): String?

    /** Распознать. Вызывается вне главного потока. */
    suspend fun transcribe(audio: SpeechAudio, languageTag: String, onProgress: (Float) -> Unit = {}): String

    /** Прервать текущее распознавание, если движок это умеет. */
    fun cancel() {}

    fun release()
}

/** Ошибка распознавания с причиной, по которой UI решает, что показать. */
class VoiceFlowException(val kind: Kind, message: String) : Exception(message) {

    enum class Kind {
        PERMISSION, MODEL_MISSING, NO_ENGINE, NETWORK, AUDIO, CANCELLED, EMPTY, UNSUPPORTED, UNKNOWN
    }
}
