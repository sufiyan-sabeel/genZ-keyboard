package com.genz.keyboard.voiceflow.tinyasr

import android.content.Context
import java.io.File

/**
 * Где лежат файлы TinyASR. Модели — только в приватной папке приложения:
 * скачивание и проверку SHA-256 добавит следующий этап, здесь только пути.
 */
object TinyAsrStore {

    private const val DIR = "tinyasr"
    const val MODEL_NAME = "model.tzf"
    const val VAD_NAME = "silero_vad.onnx"

    fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    fun modelFile(context: Context): File = File(dir(context), MODEL_NAME)

    fun vadFile(context: Context): File = File(dir(context), VAD_NAME)

    /** Оба файла на месте — движок может грузить модель. */
    fun installed(context: Context): Boolean = modelFile(context).isFile && vadFile(context).isFile

    fun delete(context: Context) {
        runCatching { modelFile(context).delete() }
        runCatching { vadFile(context).delete() }
    }
}
