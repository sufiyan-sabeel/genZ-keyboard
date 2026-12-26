package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Модели sherpa-onnx (движок из Phone Whisper).
 *
 * Каталог содержит только те модели, чей архив был скачан и распакован при разработке и чей
 * формат проверен: у Moonshine Tiny это encoder_model.ort + decoder_model_merged.ort + tokens.txt,
 * у Parakeet 110M — один model.int8.onnx + tokens.txt. Остальные модели sherpa существуют, но
 * их раскладка не проверена, поэтому в каталог они не попадают.
 */
enum class SherpaFamily { MOONSHINE, NEMO_CTC }

data class SherpaModel(
    val id: String,
    val title: String,
    val archive: String,
    /** Размер архива для скачивания, байт — из метаданных ассета GitHub. */
    val downloadBytes: Long,
    /**
     * SHA-256 архива из поля `digest` ассета GitHub Releases (не вычислен из скачанного файла).
     * Архив проверяется до распаковки: подменённый или битый не распакуется вовсе.
     */
    val sha256: String,
    /** Языки, которые модель реально знает (коды ISO 639-1). */
    val languageCodes: Set<String>,
    /** Сколько займёт распакованная модель, байт (измерено по содержимому архива). */
    val diskBytes: Long,
    val languages: String,
    val family: SherpaFamily,
    val hint: String,
    val recommended: Boolean = false
) {
    val downloadMb: Long get() = downloadBytes / (1024 * 1024)
    val diskMb: Long get() = diskBytes / (1024 * 1024)
}

object SherpaModelManager {

    private const val BASE_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models"

    val CATALOG: List<SherpaModel> = listOf(
        SherpaModel(
            id = "moonshine-tiny",
            title = "Moonshine Tiny",
            archive = "sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27",
            downloadBytes = 29_858_559L,
            sha256 = "9ec31b342d8fa3240c3b81b8f82e1cf7e3ac467c93ca5a999b741d5887164f8d",
            languageCodes = setOf("en"),
            diskBytes = 44_676_202L,
            languages = "English",
            family = SherpaFamily.MOONSHINE,
            hint = tr("Самая лёгкая: быстрый старт и мало памяти. Только английский"),
            recommended = true
        ),
        SherpaModel(
            id = "parakeet-110m",
            title = "Parakeet 110M",
            archive = "sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8",
            downloadBytes = 104_337_827L,
            sha256 = "17f945007b52ccd8b7200ffc7c5652e9e8e961dfdf479cefcabd06cf5703630b",
            languageCodes = setOf("en"),
            diskBytes = 131_684_000L,
            languages = "English",
            family = SherpaFamily.NEMO_CTC,
            hint = tr("Точнее Moonshine, но занимает больше памяти. Только английский")
        )
    )

    fun byId(id: String): SherpaModel = CATALOG.firstOrNull { it.id == id } ?: CATALOG.first()

    fun root(context: Context): File = File(context.filesDir, "sherpa").apply { mkdirs() }

    fun modelDir(context: Context, model: SherpaModel): File = File(root(context), model.archive)

    fun tokens(context: Context, model: SherpaModel): File = File(modelDir(context, model), "tokens.txt")

    /** Установлена и похожа на целую: каталог есть, tokens.txt и файлы модели на месте. */
    fun installed(context: Context, model: SherpaModel): Boolean {
        val dir = modelDir(context, model)
        if (!dir.isDirectory) return false
        if (!tokens(context, model).isFile) return false
        return when (model.family) {
            SherpaFamily.MOONSHINE -> File(dir, "encoder_model.ort").isFile && File(dir, "decoder_model_merged.ort").isFile
            SherpaFamily.NEMO_CTC -> File(dir, "model.int8.onnx").isFile
        }
    }

    fun installedBytes(context: Context): Long =
        CATALOG.sumOf { m -> modelDir(context, m).takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L }

    fun delete(context: Context, model: SherpaModel): Boolean = modelDir(context, model).deleteRecursively()

    /** Сколько нужно места: архив на время распаковки плюс сама модель. */
    fun storageCheck(context: Context, model: SherpaModel): String? {
        val needed = model.downloadBytes + model.diskBytes + 32L * 1024 * 1024
        val free = context.filesDir.usableSpace
        return if (free < needed) {
            tr("Для скачивания нужно {0} МБ, свободно {1} МБ", needed / (1024 * 1024), free / (1024 * 1024))
        } else null
    }

    /** Модель грузится в память целиком: веса плюс буферы onnxruntime. */
    fun requiredBytesFor(model: SherpaModel): Long = model.diskBytes + model.diskBytes / 4 + 192L * 1024 * 1024

    /**
     * Скачать и распаковать .tar.bz2. Архив пишется во временный файл, распаковывается в каталог
     * `.part`, и только после этого получает настоящее имя — недокачанная модель не выглядит
     * установленной.
     */
    suspend fun download(context: Context, model: SherpaModel, onProgress: (Float) -> Unit = {}): File =
        withContext(Dispatchers.IO) {
            val root = root(context)
            val target = modelDir(context, model)
            val part = File(root, "${model.archive}.part")
            val archive = File(context.cacheDir, "${model.archive}.tar.bz2")
            part.deleteRecursively()

            val conn = (URL("$BASE_URL/${model.archive}.tar.bz2").openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "GenZ-Keyboard")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw VoiceFlowException(VoiceFlowException.Kind.NETWORK, tr("Сервер моделей ответил {0}", code))
                }
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: model.downloadBytes
                var written = 0L
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                conn.inputStream.use { input ->
                    archive.outputStream().buffered().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (!currentCoroutineContext().isActive) throw CancellationException("download cancelled")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            written += n
                            onProgress((written.toFloat() / total).coerceIn(0f, 1f) * 0.8f)
                        }
                    }
                }
                val sha = digest.digest().joinToString("") { b -> "%02x".format(b) }
                if (!sha.equals(model.sha256, ignoreCase = true)) {
                    archive.delete()
                    throw VoiceFlowException(
                        VoiceFlowException.Kind.MODEL_MISSING,
                        tr("Архив модели не совпал по SHA-256 — скачивание отклонено")
                    )
                }
            } catch (t: Throwable) {
                archive.delete()
                throw t
            } finally {
                runCatching { conn.disconnect() }
            }

            part.mkdirs()
            try {
                extract(archive, part, onProgress)
            } catch (t: Throwable) {
                archive.delete()
                part.deleteRecursively()
                throw VoiceFlowException(
                    VoiceFlowException.Kind.MODEL_MISSING,
                    tr("Не удалось распаковать архив модели")
                )
            }
            archive.delete()
            if (target.exists()) target.deleteRecursively()
            if (!part.renameTo(target)) {
                part.deleteRecursively()
                throw VoiceFlowException(VoiceFlowException.Kind.UNKNOWN, tr("Не удалось сохранить модель в память телефона"))
            }
            if (!installed(context, model)) {
                target.deleteRecursively()
                throw VoiceFlowException(VoiceFlowException.Kind.MODEL_MISSING, tr("В архиве модели нет ожидаемых файлов"))
            }
            onProgress(1f)
            target
        }

    /** tar.bz2 → каталог. Внутри архива верхняя папка, её содержимое и нужно. */
    private fun extract(archive: File, dest: File, onProgress: (Float) -> Unit) {
        BZip2CompressorInputStream(BufferedInputStream(archive.inputStream())).use { bz ->
            TarArchiveInputStream(bz).use { tar ->
                var count = 0
                while (true) {
                    val entry = tar.nextEntry ?: break
                    if (!entry.isDirectory) {
                        val name = entry.name.substringAfter('/', entry.name)
                        if (name.isBlank()) continue
                        val out = File(dest, name)
                        out.parentFile?.mkdirs()
                        out.outputStream().buffered().use { o -> tar.copyTo(o) }
                        count++
                        if (count % 4 == 0) onProgress(0.8f + (count % 20) / 100f)
                    }
                }
            }
        }
    }
}
