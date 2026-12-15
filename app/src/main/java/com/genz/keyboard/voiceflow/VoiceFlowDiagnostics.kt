package com.genz.keyboard.voiceflow

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Журнал VoiceFlow для телефона без компьютера.
 *
 * Пользователь не может снять logcat, поэтому приложение само записывает ключевые события —
 * движок, модель, длительность записи, время загрузки и распознавания, текст ошибок — и отдаёт
 * файл через системное «Поделиться» (почта, WhatsApp, Drive). Ничего лишнего: без аудио, без
 * расшифровок, без ключей.
 */
object VoiceFlowDiagnostics {

    private const val MAX_LINES = 400
    private const val FILE_NAME = "voiceflow-diagnostics.txt"
    private val lines = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun log(event: String, detail: String = "") {
        val line = buildString {
            append(stamp.format(Date()))
            append("  ")
            append(event)
            if (detail.isNotBlank()) {
                append("  ")
                append(detail)
            }
        }
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    @Synchronized
    fun snapshot(): List<String> = lines.toList()

    /** Записать журнал в файл и вернуть его — для отправки через share sheet. */
    fun writeFile(context: Context): File {
        val dir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
        val file = File(dir, FILE_NAME)
        val header = buildString {
            appendLine("GenZ VoiceFlow diagnostics")
            appendLine("time: ${Date()}")
            appendLine("package: ${context.packageName}")
            appendLine("app version: ${appVersion(context)}")
            appendLine("android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
            appendLine("device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("abis: ${android.os.Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("cores: ${Runtime.getRuntime().availableProcessors()}")
            appendLine("--- events ---")
        }
        file.writeText(header + snapshot().joinToString("\n") + "\n")
        return file
    }

    /** Системное «Поделиться» — работает без компьютера и без прав. */
    fun share(context: Context) {
        val file = writeFile(context)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "GenZ VoiceFlow diagnostics")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share diagnostics").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    private fun appVersion(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName} (${info.longVersionCode})"
    }.getOrDefault("unknown")
}
