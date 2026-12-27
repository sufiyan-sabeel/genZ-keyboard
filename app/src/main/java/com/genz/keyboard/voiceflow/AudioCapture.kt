package com.genz.keyboard.voiceflow

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Запись микрофона для локального и облачного распознавания.
 *
 * Пишет всегда 16 кГц моно PCM 16 бит: так ждут и whisper.cpp, и облачные сервисы. Держит только сэмплы
 * (минута — около 1,9 МБ), ничего не сохраняет на диск сам: файл создаётся, только когда он нужен движку.
 */
class AudioCapture(private val context: Context) {

    companion object {
        const val SAMPLE_RATE = 16_000
        /** Дольше пяти минут в память не пишем: это уже не диктовка. */
        const val MAX_MS = 5 * 60 * 1000
        private const val CHUNK = 1600 // 100 мс
    }

    /** Громкость 0..1 — для волны и пульсации. */
    var level by mutableFloatStateOf(0f)
        private set

    /** Сколько уже записано. */
    var elapsedMs by mutableLongStateOf(0L)
        private set

    /** Пауза: микрофон остаётся открытым, но новые куски в запись не попадают. */
    var paused by mutableStateOf(false)
        private set

    private var recorder: AudioRecord? = null
    private var job: Job? = null
    private val chunks = ArrayList<ShortArray>()
    private var readFailed = false

    val running: Boolean get() = job?.isActive == true

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /**
     * Начать запись. Возвращает false, если микрофон занят или не инициализировался —
     * вызывающий обязан показать это пользователю, а не делать вид, что пишет.
     */
    fun start(scope: CoroutineScope): Boolean {
        if (running) return true
        if (!hasPermission()) return false
        synchronized(chunks) { chunks.clear() }
        readFailed = false
        paused = false
        level = 0f
        elapsedMs = 0L

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return false
        val bufferBytes = maxOf(minBuffer, CHUNK * 2 * 4)

        val rec = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
        }.getOrNull() ?: return false
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { rec.release() }
            return false
        }
        val started = runCatching { rec.startRecording() }.isSuccess
        if (!started) {
            runCatching { rec.release() }
            return false
        }
        recorder = rec

        job = scope.launch(Dispatchers.IO) {
            val buffer = ShortArray(CHUNK)
            var total = 0L
            while (isActive) {
                val n = runCatching { rec.read(buffer, 0, buffer.size) }.getOrDefault(-1)
                if (n <= 0) {
                    if (n < 0) { readFailed = true; break }
                    continue
                }
                val chunk = buffer.copyOf(n)
                if (paused) {
                    // на паузе микрофон читаем, но в запись не пишем и время не идёт
                    level = 0f
                    continue
                }
                synchronized(chunks) { chunks.add(chunk) }
                total += n
                level = rms(chunk)
                elapsedMs = total * 1000L / SAMPLE_RATE
                if (elapsedMs >= MAX_MS) break
            }
            level = 0f
        }
        return true
    }

    private fun rms(chunk: ShortArray): Float {
        if (chunk.isEmpty()) return 0f
        var sum = 0.0
        for (s in chunk) {
            val v = s / 32768.0
            sum += v * v
        }
        // корень из среднего квадрата даёт 0.02..0.2 для обычной речи: растягиваем до 0..1 для экрана
        return (sqrt(sum / chunk.size) * 6.0).toFloat().coerceIn(0f, 1f)
    }

    /** Остановить и отдать записанное. null — ничего не записалось. */
    fun stop(): SpeechAudio? {
        stopRecording()
        val all = synchronized(chunks) {
            val size = chunks.sumOf { it.size }
            val out = ShortArray(size)
            var at = 0
            for (c in chunks) {
                System.arraycopy(c, 0, out, at, c.size)
                at += c.size
            }
            chunks.clear()
            out
        }
        return if (all.isEmpty()) null else SpeechAudio(all, SAMPLE_RATE)
    }

    fun cancel() {
        stopRecording()
        synchronized(chunks) { chunks.clear() }
        level = 0f
        elapsedMs = 0L
    }

    private fun stopRecording() {
        val rec = recorder ?: return
        recorder = null
        runCatching { rec.stop() }
        runCatching { rec.release() }
        job?.cancel()
        job = null
    }

    val lastReadFailed: Boolean get() = readFailed
}
