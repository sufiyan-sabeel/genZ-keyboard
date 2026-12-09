package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * JNI-мост в whisper.cpp. Библиотека собирается из `src/main/cpp` (см. CMakeLists.txt) и грузится
 * лениво: если сборка без нативной части, приложение просто считает движок недоступным.
 */
object WhisperNative {

    val loaded: Boolean by lazy {
        runCatching { System.loadLibrary("genzwhisper") }.isSuccess
    }

    /** Создать контекст по файлу модели; 0 — не удалось. */
    external fun init(path: String, threads: Int): Long

    /** Распознать PCM 16 кГц моно в float [-1..1]. Пустая строка — речь не найдена. */
    external fun transcribe(ctx: Long, pcm: FloatArray, language: String): String

    external fun free(ctx: Long)
}

/**
 * Локальное распознавание через whisper.cpp: без интернета, без ключей, без отправки звука куда-либо.
 * Модель грузится один раз и держится до [release]; на время загрузки UI показывает прогресс «готовлю движок».
 */
class WhisperEngine(private val context: Context, private val modelId: String) : SpeechEngine {

    override val id: String = "local"
    override val title: String = tr("На телефоне (whisper.cpp)")
    override val isLocal: Boolean = true
    override val requiresNetwork: Boolean = false

    private var handle: Long = 0L
    private var loadedModel: File? = null

    override fun ready(): Boolean = WhisperNative.loaded && WhisperModelManager.installed(context, modelId)

    override fun notReadyReason(): String? = when {
        !WhisperNative.loaded ->
            tr("В этой сборке нет нативной библиотеки whisper.cpp — локальное распознавание недоступно")
        !WhisperModelManager.installed(context, modelId) ->
            tr("Модель «{0}» не скачана: Настройки → Голос → Модели", WhisperModelManager.byId(modelId).title)
        else -> null
    }

    private fun ensureLoaded(): Long {
        val file = WhisperModelManager.file(context, modelId)
        if (handle != 0L && loadedModel == file) return handle
        if (handle != 0L) {
            runCatching { WhisperNative.free(handle) }
            handle = 0L
        }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val created = WhisperNative.init(file.absolutePath, threads)
        if (created == 0L) {
            throw VoiceFlowException(
                VoiceFlowException.Kind.MODEL_MISSING,
                tr("Не удалось загрузить модель распознавания")
            )
        }
        handle = created
        loadedModel = file
        return created
    }

    override suspend fun transcribe(audio: SpeechAudio, languageTag: String, onProgress: (Float) -> Unit): String =
        withContext(Dispatchers.Default) {
            onProgress(0.05f)
            val ctx = ensureLoaded()
            onProgress(0.15f)
            if (audio.samples.isEmpty()) {
                throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Ничего не записалось"))
            }
            val lang = languageTag.substringBefore('-').lowercase()
            val text = runCatching { WhisperNative.transcribe(ctx, audio.toFloats(), lang) }
                .getOrElse { e ->
                    if (e is VoiceFlowException) throw e
                    throw VoiceFlowException(
                        VoiceFlowException.Kind.UNKNOWN,
                        e.message ?: tr("Распознавание не удалось")
                    )
                }
            onProgress(1f)
            if (text.isBlank()) {
                throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Речь не распознана"))
            }
            text.trim()
        }

    override fun release() {
        if (handle != 0L) {
            runCatching { WhisperNative.free(handle) }
            handle = 0L
            loadedModel = null
        }
    }
}
