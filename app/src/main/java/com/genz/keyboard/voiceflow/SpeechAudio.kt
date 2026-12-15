package com.genz.keyboard.voiceflow

import java.io.File
import java.io.OutputStream

/**
 * Записанная речь: моно, PCM 16 бит. whisper.cpp и облачные сервисы ждут именно такой вход,
 * поэтому запись всегда приводится к одному виду — 16 кГц.
 */
class SpeechAudio(val samples: ShortArray, val sampleRate: Int) {

    val durationMs: Long get() = if (sampleRate <= 0) 0L else samples.size * 1000L / sampleRate

    fun toFloats(): FloatArray = FloatArray(samples.size) { samples[it] / 32768f }

    /** Громкость в долях от максимума — для волны на экране записи. */
    fun peakLevel(): Float {
        if (samples.isEmpty()) return 0f
        var peak = 0
        for (s in samples) {
            val v = if (s < 0) -s.toInt() else s.toInt()
            if (v > peak) peak = v
        }
        return (peak / 32768f).coerceIn(0f, 1f)
    }
}

/** WAV-файл: 44 байта заголовка RIFF и следом сырые сэмплы. */
object WavIo {

    fun write(file: File, audio: SpeechAudio) {
        file.outputStream().buffered().use { write(it, audio) }
    }

    /** Тот же WAV, но в поток: облачному движку файл на диске не нужен. */
    fun write(out: OutputStream, audio: SpeechAudio) {
        val dataSize = audio.samples.size * 2
        val byteRate = audio.sampleRate * 2
        run {
            fun i32(v: Int) = byteArrayOf(
                (v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(),
                ((v shr 16) and 0xFF).toByte(), ((v shr 24) and 0xFF).toByte()
            )

            fun i16(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())

            out.write("RIFF".toByteArray())
            out.write(i32(36 + dataSize))
            out.write("WAVE".toByteArray())
            out.write("fmt ".toByteArray())
            out.write(i32(16))
            out.write(i16(1))               // PCM
            out.write(i16(1))               // моно
            out.write(i32(audio.sampleRate))
            out.write(i32(byteRate))
            out.write(i16(2))               // выравнивание блока
            out.write(i16(16))              // бит на сэмпл
            out.write("data".toByteArray())
            out.write(i32(dataSize))
            val bytes = ByteArray(dataSize)
            for (i in audio.samples.indices) {
                val s = audio.samples[i].toInt()
                bytes[i * 2] = (s and 0xFF).toByte()
                bytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
            }
            out.write(bytes)
        }
    }

    /** Размер WAV в байтах для [durationMs] — чтобы предупредить о большом файле до отправки. */
    fun sizeFor(durationMs: Long, sampleRate: Int): Long = 44L + durationMs * sampleRate * 2L / 1000L
}
