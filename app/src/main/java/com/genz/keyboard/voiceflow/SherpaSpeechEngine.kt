package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.tr
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Локальный движок на sherpa-onnx — тот же, что использует Phone Whisper.
 *
 * Реализует существующий [SpeechEngine], поэтому VoiceFlow работает с ним так же, как с
 * whisper.cpp: тот же [SpeechAudio] (16 кГц моно PCM16), тот же результат, та же отмена.
 */
class SherpaSpeechEngine(
    private val context: Context,
    private val modelId: String
) : SpeechEngine {

    override val id: String = "sherpa"
    override val title: String = tr("На телефоне (sherpa-onnx)")
    override val isLocal: Boolean = true
    override val requiresNetwork: Boolean = false

    private var recognizer: OfflineRecognizer? = null
    private var loadedModel: String? = null
    @Volatile private var cancelled = false

    private val model: SherpaModel get() = SherpaModelManager.byId(modelId)

    override fun ready(): Boolean = SherpaNative.supportedAbi && SherpaNative.loaded && SherpaModelManager.installed(context, model)

    override fun notReadyReason(): String? {
        if (!SherpaNative.supportedAbi) {
            return tr("sherpa-onnx собран только для arm64 и armv7 — на этом устройстве он недоступен")
        }
        if (!SherpaNative.loaded) {
            return tr("В этой сборке нет библиотеки sherpa-onnx — локальное распознавание недоступно")
        }
        if (!SherpaModelManager.installed(context, model)) {
            return tr("Модель «{0}» не скачана: Настройки → Голос → Модели", model.title)
        }
        val memory = SherpaMemory.check(context, model)
        return if (memory.enough) null else memory.reason
    }

    private fun buildConfig(): OfflineRecognizerConfig {
        val dir = SherpaModelManager.modelDir(context, model).absolutePath
        val tokens = File(dir, "tokens.txt").absolutePath
        val modelConfig = OfflineModelConfig(
            tokens = tokens,
            numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
            debug = false,
            provider = "cpu"
        )
        when (model.family) {
            SherpaFamily.MOONSHINE -> modelConfig.moonshine = OfflineMoonshineModelConfig(
                encoder = "$dir/encoder_model.ort",
                mergedDecoder = "$dir/decoder_model_merged.ort"
            )
            SherpaFamily.NEMO_CTC -> modelConfig.nemo = OfflineNemoEncDecCtcModelConfig(
                model = "$dir/model.int8.onnx"
            )
        }
        return OfflineRecognizerConfig(modelConfig = modelConfig)
    }

    private fun ensureLoaded(): OfflineRecognizer {
        val dir = SherpaModelManager.modelDir(context, model).absolutePath
        recognizer?.let { if (loadedModel == dir) return it }
        release()
        val created = try {
            OfflineRecognizer(null, buildConfig())
        } catch (o: OutOfMemoryError) {
            throw VoiceFlowException(
                VoiceFlowException.Kind.MODEL_MISSING,
                tr("Не хватает памяти для модели «{0}». Возьмите модель поменьше", model.title)
            )
        } catch (t: Throwable) {
            throw VoiceFlowException(
                VoiceFlowException.Kind.MODEL_MISSING,
                tr("Не удалось загрузить модель «{0}»", model.title)
            )
        }
        recognizer = created
        loadedModel = dir
        return created
    }

    override suspend fun transcribe(audio: SpeechAudio, languageTag: String, onProgress: (Float) -> Unit): String =
        withContext(Dispatchers.Default) {
            cancelled = false
            onProgress(0.05f)
            if (audio.samples.isEmpty()) {
                throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Ничего не записалось"))
            }
            val rec = ensureLoaded()
            onProgress(0.2f)
            val stream = rec.createStream()
            try {
                stream.acceptWaveform(audio.toFloats(), audio.sampleRate)
                onProgress(0.5f)
                if (cancelled) throw VoiceFlowException(VoiceFlowException.Kind.CANCELLED, tr("Отменено"))
                rec.decode(stream)
                val text = runCatching { rec.getResult(stream).text }.getOrDefault("").trim()
                if (cancelled) throw VoiceFlowException(VoiceFlowException.Kind.CANCELLED, tr("Отменено"))
                onProgress(1f)
                if (text.isEmpty()) throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Речь не распознана"))
                text
            } finally {
                runCatching { stream.release() }
            }
        }

    override fun cancel() {
        cancelled = true
    }

    override fun release() {
        runCatching { recognizer?.release() }
        recognizer = null
        loadedModel = null
    }
}

/** Загрузка нативной библиотеки проверяется один раз за процесс. */
object SherpaNative {

    /** Библиотеки sherpa лежат только в arm64-v8a и armeabi-v7a: на x86 их нет. */
    val supportedAbi: Boolean by lazy {
        android.os.Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" }
    }

    val loaded: Boolean by lazy {
        if (!supportedAbi) false else runCatching { System.loadLibrary("sherpa-onnx-jni") }.isSuccess
    }
}

/** Проверка памяти под модель sherpa: веса плюс буферы onnxruntime плюс запас. */
object SherpaMemory {

    data class Check(val availableBytes: Long, val requiredBytes: Long, val enough: Boolean, val reason: String? = null)

    fun check(context: Context, model: SherpaModel): Check {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            ?: return Check(0, 0, enough = true)
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val required = SherpaModelManager.requiredBytesFor(model)
        val enough = info.availMem >= required && !info.lowMemory
        val reason = when {
            enough -> null
            info.lowMemory -> tr("Телефон на пределе памяти. Модель «{0}» не запустится", model.title)
            else -> tr("Для модели «{0}» нужно около {1} МБ, свободно {2} МБ",
                model.title, required / (1024 * 1024), info.availMem / (1024 * 1024))
        }
        return Check(info.availMem, required, enough, reason)
    }
}
