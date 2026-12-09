package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Скачивание и проверка моделей whisper.cpp.
 *
 * Модели лежат на huggingface.co (репозиторий ggerganov/whisper.cpp) в формате ggml. Размер и SHA-256
 * закреплены здесь: подменённый или недокачанный файл не пройдёт проверку и не будет установлен.
 */
object WhisperModelManager {

    data class Model(
        val id: String,
        val title: String,
        val sizeBytes: Long,
        val sha256: String,
        /** Для каких телефонов: подсказка в настройках. */
        val hint: String
    ) {
        val url: String get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-$id-q5_1.bin"
        val fileName: String get() = "ggml-$id-q5_1.bin"
        val sizeMb: Long get() = sizeBytes / (1024 * 1024)
    }

    val CATALOG: List<Model> = listOf(
        Model(
            "tiny", "Tiny", 32_152_673L,
            "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7",
            "Быстро и мало памяти. Для заметок на ходу, точность ниже."
        ),
        Model(
            "base", "Base", 59_707_625L,
            "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
            "Разумный выбор: заметно точнее Tiny, работает на большинстве телефонов."
        ),
        Model(
            "small", "Small", 190_085_487L,
            "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb",
            "Самая точная из трёх, но нужен телефон с 6 ГБ памяти и больше."
        )
    )

    fun byId(id: String): Model = CATALOG.firstOrNull { it.id == id } ?: CATALOG.first()

    fun dir(context: Context): File = File(context.filesDir, "whisper").apply { mkdirs() }

    fun file(context: Context, id: String): File = File(dir(context), byId(id).fileName)

    fun installed(context: Context, id: String): Boolean = file(context, id).let { it.isFile && it.length() == byId(id).sizeBytes }

    fun installedBytes(context: Context): Long =
        CATALOG.sumOf { m -> file(context, m.id).takeIf { it.isFile }?.length() ?: 0L }

    fun delete(context: Context, id: String): Boolean = file(context, id).delete()

    /**
     * Скачать модель. Файл сначала пишется как `.part`, проверяется по размеру и SHA-256,
     * и только потом получает настоящее имя: недокачанная модель не выглядит установленной.
     */
    suspend fun download(context: Context, model: Model, onProgress: (Float) -> Unit = {}): File =
        withContext(Dispatchers.IO) {
            val dir = dir(context)
            val target = File(dir, model.fileName)
            val part = File(dir, "${model.fileName}.part")
            if (part.exists()) part.delete()

            val conn = (URL(model.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "GenZ-Keyboard")
                setRequestProperty("Accept", "*/*")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw VoiceFlowException(
                        VoiceFlowException.Kind.NETWORK,
                        tr("Сервер моделей ответил {0}", code)
                    )
                }
                val total = conn.contentLengthLong
                val digest = MessageDigest.getInstance("SHA-256")
                var written = 0L
                conn.inputStream.use { input ->
                    part.outputStream().buffered().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!currentCoroutineContext().isActive) {
                                throw CancellationException("download cancelled")
                            }
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            written += n
                            if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                if (written != model.sizeBytes) {
                    part.delete()
                    throw VoiceFlowException(
                        VoiceFlowException.Kind.NETWORK,
                        tr("Модель скачалась не целиком: {0} из {1} байт", written, model.sizeBytes)
                    )
                }
                val sha = digest.digest().joinToString("") { b -> "%02x".format(b) }
                if (model.sha256.isNotBlank() && !sha.equals(model.sha256, ignoreCase = true)) {
                    part.delete()
                    throw VoiceFlowException(
                        VoiceFlowException.Kind.NETWORK,
                        tr("Файл модели повреждён: контрольная сумма не совпала")
                    )
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.delete()
                    throw VoiceFlowException(
                        VoiceFlowException.Kind.UNKNOWN,
                        tr("Не удалось сохранить модель в память телефона")
                    )
                }
                onProgress(1f)
                target
            } finally {
                runCatching { conn.disconnect() }
            }
        }
}
