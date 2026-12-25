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

    /** Попросить текущее распознавание остановиться: whisper_full проверяет флаг между кусками. */
    external fun cancel(ctx: Long)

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
    @Volatile private var cancelled = false

    override fun ready(): Boolean = WhisperNative.loaded && WhisperModelManager.installed(context, modelId)

    override fun notReadyReason(): String? {
        if (!WhisperNative.loaded) {
            return tr("В этой сборке нет нативной библиотеки whisper.cpp — локальное распознавание недоступно")
        }
        val model = WhisperModelManager.byId(modelId)
        if (!WhisperModelManager.installed(context, modelId)) {
            return tr("Модель «{0}» не скачана: Настройки → Голос → Модели", model.title)
        }
        val memory = WhisperModelManager.memoryCheck(context, model)
        return if (memory.enough) null else memory.reason
    }

    private fun ensureLoaded(): Long {
        val file = WhisperModelManager.file(context, modelId)
        if (handle != 0L && loadedModel == file) return handle
        if (handle != 0L) {
            runCatching { WhisperNative.free(handle) }
            handle = 0L
        }
        // Половина ядер — потолок 4: на телефоне остальные ядра слабые, и лишние потоки только
        // мешают друг другу (распознавание выглядело зависшим именно из-за этого).
        val cores = Runtime.getRuntime().availableProcessors()
        val threads = (cores / 2).coerceIn(2, 4)
        // нативный код может не получить память: это не повод ронять клавиатуру
        val created = try {
            WhisperNative.init(file.absolutePath, threads)
        } catch (o: OutOfMemoryError) {
            throw VoiceFlowException(
                VoiceFlowException.Kind.MODEL_MISSING,
                tr("Не хватает памяти для модели «{0}». Возьмите модель поменьше", WhisperModelManager.byId(modelId).title)
            )
        }
        if (created == 0L) {
            throw VoiceFlowException(
                VoiceFlowException.Kind.MODEL_MISSING,
                tr("Не удалось загрузить модель распознавания — возможно, не хватает памяти")
            )
        }
        handle = created
        loadedModel = file
        return created
    }

    override suspend fun transcribe(audio: SpeechAudio, languageTag: String, onProgress: (Float) -> Unit): String =
        withContext(Dispatchers.Default) {
            cancelled = false
            onProgress(0.05f)
            val ctx = ensureLoaded()
            onProgress(0.15f)
            if (audio.samples.isEmpty()) {
                throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Ничего не записалось"))
            }
            val lang = languageTag.substringBefore('-').lowercase()
            val text = try {
                WhisperNative.transcribe(ctx, audio.toFloats(), lang)
            } catch (o: OutOfMemoryError) {
                throw VoiceFlowException(
                    VoiceFlowException.Kind.MODEL_MISSING,
                    tr("Не хватает памяти для распознавания. Возьмите модель поменьше")
                )
            } catch (e: VoiceFlowException) {
                throw e
            } catch (e: Throwable) {
                throw VoiceFlowException(
                    VoiceFlowException.Kind.UNKNOWN,
                    e.message ?: tr("Распознавание не удалось")
                )
            }
            if (cancelled) throw VoiceFlowException(VoiceFlowException.Kind.CANCELLED, tr("Отменено"))
            onProgress(1f)
            if (text.isBlank()) {
                throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Речь не распознана"))
            }
            text.trim()
        }

    override fun cancel() {
        cancelled = true
        if (handle != 0L) runCatching { WhisperNative.cancel(handle) }
    }

    override fun release() {
        if (handle != 0L) {
            runCatching { WhisperNative.free(handle) }
            handle = 0L
            loadedModel = null
        }
    }
}
