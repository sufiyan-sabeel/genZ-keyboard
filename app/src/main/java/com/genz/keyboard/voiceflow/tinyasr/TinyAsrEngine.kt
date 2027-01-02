package com.genz.keyboard.voiceflow.tinyasr

import android.content.Context
import com.genz.keyboard.tr
import com.genz.keyboard.voiceflow.SpeechAudio
import com.genz.keyboard.voiceflow.SpeechEngine
import com.genz.keyboard.voiceflow.VoiceFlowException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Локальное распознавание на TinyASR (Rust, C API через JNI).
 *
 * Модель — файл `.tzf`, плюс `silero_vad.onnx`; оба лежат в приватной папке приложения.
 * Движок не знает про интернет: если файлов нет, он честно говорит, чего не хватает.
 */
class TinyAsrEngine(
    private val context: Context,
    private val modelFile: File,
    private val vadFile: File,
    private val languageCode: String
) : SpeechEngine {

    override val id: String = "tinyasr"
    override val title: String = tr("На телефоне (TinyASR)")
    override val isLocal: Boolean = true
    override val requiresNetwork: Boolean = false

    private var models: Long = 0L
    @Volatile private var cancelled = false
    @Volatile private var session: Long = 0L

    override fun ready(): Boolean =
        TinyAsrNative.loaded && modelFile.isFile && vadFile.isFile

    override fun notReadyReason(): String? {
        if (!TinyAsrNative.loaded) {
            return tr("В этой сборке нет нативной библиотеки TinyASR")
        }
        if (!modelFile.isFile) return tr("Модель TinyASR не скачана")
        if (!vadFile.isFile) return tr("Не хватает файла silero_vad.onnx")
        return null
    }

    private fun ensureLoaded(): Long {
        if (models != 0L) return models
        val err = arrayOf("")
        val cores = Runtime.getRuntime().availableProcessors()
        val threads = (cores / 2).coerceIn(1, 4)
        val handle = TinyAsrNative.nativeLoad(modelFile.absolutePath, vadFile.absolutePath, threads, err)
        if (handle == 0L) {
            throw VoiceFlowException(
                VoiceFlowException.Kind.MODEL_MISSING,
                tr("TinyASR не смог загрузить модель: {0}", err[0].ifBlank { tr("причина неизвестна") })
            )
        }
        models = handle
        return handle
    }

    override suspend fun transcribe(
        audio: SpeechAudio,
        languageTag: String,
        onProgress: (Float) -> Unit
    ): String = withContext(Dispatchers.Default) {
        cancelled = false
        val m = ensureLoaded()
        val code = languageCode.ifBlank { languageTag.substringBefore('-').lowercase() }
        val err = arrayOf("")
        val s = TinyAsrNative.nativeSessionNew(m, code, 0, err)
        if (s == 0L) {
            throw VoiceFlowException(
                VoiceFlowException.Kind.UNSUPPORTED,
                tr("TinyASR не принял язык «{0}»: {1}", code, err[0].ifBlank { tr("причина неизвестна") })
            )
        }
        session = s
        try {
            val pcm = audio.toFloats()
            val chunk = 16_000 // секунда звука за раз: события приходят по мере речи
            var committed = emptyList<TinyAsrEvents.Word>()
            var replace: List<TinyAsrEvents.Word>? = null
            var at = 0
            while (at < pcm.size) {
                if (cancelled) throw VoiceFlowException(VoiceFlowException.Kind.CANCELLED, tr("Отменено"))
                val n = minOf(chunk, pcm.size - at)
                val batch = TinyAsrEvents.parse(TinyAsrNative.nativeSessionPush(s, pcm.copyOfRange(at, at + n), n))
                committed = committed + batch.committed
                if (batch.replace != null) replace = batch.replace
                at += n
                onProgress(at.toFloat() / pcm.size.coerceAtLeast(1))
            }
            val last = TinyAsrEvents.parse(TinyAsrNative.nativeSessionFinish(s))
            committed = committed + last.committed
            if (last.replace != null) replace = last.replace
            TinyAsrEvents.transcript(committed, replace)
        } finally {
            TinyAsrNative.nativeSessionFree(s)
            session = 0L
        }
    }

    override fun cancel() {
        cancelled = true
    }

    override fun release() {
        if (session != 0L) {
            TinyAsrNative.nativeSessionFree(session)
            session = 0L
        }
        if (models != 0L) {
            TinyAsrNative.nativeFree(models)
            models = 0L
        }
    }
}
