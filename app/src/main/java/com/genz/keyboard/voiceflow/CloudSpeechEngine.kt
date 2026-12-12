package com.genz.keyboard.voiceflow

import com.genz.keyboard.AiKeys
import com.genz.keyboard.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Облачное распознавание через сервис с API как у OpenAI (`POST {base}/audio/transcriptions`).
 *
 * Ключ берётся из уже сохранённых ключей ИИ (они лежат в зашифрованном виде), поэтому отдельного
 * хранилища секретов здесь не нужно. Ничего не отправляется, пока пользователь сам не выбрал
 * облачный движок в настройках и не нажал микрофон.
 */
/**
 * Разбор ответа облачного сервиса. Отдельно от движка, чтобы правила можно было покрыть тестом
 * без сети и без Android.
 */
object CloudFailureRules {

    enum class Reason { AUTH, NOT_FOUND, RATE_LIMIT, SERVER, REQUEST, UNKNOWN }

    fun classify(code: Int): Reason = when {
        code == 401 || code == 403 -> Reason.AUTH
        code == 404 || code == 405 -> Reason.NOT_FOUND
        code == 429 -> Reason.RATE_LIMIT
        code in 400..499 -> Reason.REQUEST
        code >= 500 -> Reason.SERVER
        else -> Reason.UNKNOWN
    }
}

class CloudSpeechEngine(
    private val keys: AiKeys,
    private val baseUrlOverride: String,
    private val model: String
) : SpeechEngine {

    override val id: String = "cloud"
    override val title: String = tr("Облако")
    override val isLocal: Boolean = false
    override val requiresNetwork: Boolean = true

    private data class Endpoint(val baseUrl: String, val apiKey: String, val model: String, val name: String)

    private var connection: HttpURLConnection? = null
    @Volatile private var cancelled = false

    private fun endpoint(): Endpoint? {
        if (baseUrlOverride.isNotBlank()) {
            // свой сервер: только https и только ключ, сохранённый для этого же адреса
            if (!CloudEndpointRules.isSecureBaseUrl(baseUrlOverride)) return null
            val base = baseUrlOverride.trim().trimEnd('/')
            val key = CloudEndpointRules.keyForOverride(base, keys.custom.map { it.base() to it.key })
            return Endpoint(base, key, model, tr("Свой сервер"))
        }
        if (keys.openai.isNotBlank()) {
            return Endpoint("https://api.openai.com/v1", keys.openai, model.ifBlank { "whisper-1" }, "OpenAI")
        }
        if (keys.groq.isNotBlank()) {
            return Endpoint("https://api.groq.com/openai/v1", keys.groq, model.ifBlank { "whisper-large-v3" }, "Groq")
        }
        keys.custom.firstOrNull { it.format == "openai" && it.url.isNotBlank() && CloudEndpointRules.isSecureBaseUrl(it.base()) }?.let { c ->
            return Endpoint(c.base(), c.key, model.ifBlank { "whisper-1" }, c.title)
        }
        return null
    }

    override fun ready(): Boolean = endpoint() != null

    override fun notReadyReason(): String? = when {
        baseUrlOverride.isNotBlank() && !CloudEndpointRules.isSecureBaseUrl(baseUrlOverride) ->
            tr("Адрес своего сервера должен начинаться с https://")
        endpoint() == null -> tr("Нужен ключ OpenAI или Groq (или свой сервис с API как у OpenAI)")
        else -> null
    }

    override suspend fun transcribe(audio: SpeechAudio, languageTag: String, onProgress: (Float) -> Unit): String =
        withContext(Dispatchers.IO) {
            val ep = endpoint() ?: throw VoiceFlowException(
                VoiceFlowException.Kind.NO_ENGINE,
                tr("Нужен ключ облачного сервиса")
            )
            if (audio.samples.isEmpty()) {
                throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Ничего не записалось"))
            }
            cancelled = false
            val boundary = "----genz${UUID.randomUUID().toString().replace("-", "")}"
            val wav = ByteArrayOutputStream().also { WavIo.write(it, audio) }.toByteArray()

            val body = ByteArrayOutputStream().apply {
                fun text(s: String) = write(s.toByteArray(Charsets.UTF_8))
                text("--$boundary\r\n")
                text("Content-Disposition: form-data; name=\"file\"; filename=\"dictation.wav\"\r\n")
                text("Content-Type: audio/wav\r\n\r\n")
                write(wav)
                text("\r\n--$boundary\r\n")
                text("Content-Disposition: form-data; name=\"model\"\r\n\r\n")
                text(ep.model)
                text("\r\n--$boundary\r\n")
                text("Content-Disposition: form-data; name=\"response_format\"\r\n\r\njson")
                val lang = languageTag.substringBefore('-')
                if (lang.isNotBlank()) {
                    text("\r\n--$boundary\r\n")
                    text("Content-Disposition: form-data; name=\"language\"\r\n\r\n")
                    text(lang)
                }
                text("\r\n--$boundary--\r\n")
            }.toByteArray()

            onProgress(0.2f)
            val url = URL("${ep.baseUrl}/audio/transcriptions")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Content-Length", body.size.toString())
                if (ep.apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${ep.apiKey}")
            }
            connection = conn
            try {
                if (!currentCoroutineContext().isActive) {
                    throw VoiceFlowException(VoiceFlowException.Kind.CANCELLED, tr("Отменено"))
                }
                conn.outputStream.use { it.write(body) }
                onProgress(0.6f)
                val code = conn.responseCode
                if (cancelled) throw VoiceFlowException(VoiceFlowException.Kind.CANCELLED, tr("Отменено"))
                if (code !in 200..299) {
                    val err = runCatching { conn.errorStream?.bufferedReader()?.use { r -> r.readText() } }.getOrNull()
                    val server = err?.let {
                        runCatching { JSONObject(it).optJSONObject("error")?.optString("message") }.getOrNull()
                    }?.takeIf { it.isNotBlank() }
                    // «что случилось» и «что делать» — разными словами, а не одним «ошибка сети»
                    val advice = when (CloudFailureRules.classify(code)) {
                        CloudFailureRules.Reason.AUTH ->
                            tr("Ключ {0} не принят. Проверьте ключ в настройках ИИ", ep.name)
                        CloudFailureRules.Reason.NOT_FOUND ->
                            tr("{0}: адрес распознавания не найден. Проверьте адрес сервиса", ep.name)
                        CloudFailureRules.Reason.RATE_LIMIT ->
                            tr("{0}: слишком много запросов. Подождите минуту", ep.name)
                        CloudFailureRules.Reason.SERVER ->
                            tr("{0}: сервис недоступен ({1}). Попробуйте позже", ep.name, code)
                        CloudFailureRules.Reason.REQUEST ->
                            tr("{0}: запрос отклонён ({1})", ep.name, code)
                        CloudFailureRules.Reason.UNKNOWN ->
                            tr("{0}: сервер ответил {1}", ep.name, code)
                    }
                    throw VoiceFlowException(
                        VoiceFlowException.Kind.NETWORK,
                        if (server != null) "$advice — $server" else advice
                    )
                }
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                onProgress(0.9f)
                val text = runCatching { JSONObject(raw).optString("text") }.getOrDefault("")
                if (text.isBlank()) {
                    throw VoiceFlowException(VoiceFlowException.Kind.EMPTY, tr("Речь не распознана"))
                }
                onProgress(1f)
                text.trim()
            } catch (e: VoiceFlowException) {
                throw e
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.net.SocketTimeoutException) {
                throw VoiceFlowException(VoiceFlowException.Kind.NETWORK, tr("Сервер не ответил вовремя"))
            } catch (e: java.io.IOException) {
                throw VoiceFlowException(VoiceFlowException.Kind.NETWORK, tr("Нет связи с сервером распознавания"))
            } finally {
                connection = null
                runCatching { conn.disconnect() }
            }
        }

    override fun cancel() {
        cancelled = true
        runCatching { connection?.disconnect() }
        connection = null
    }

    override fun release() {
        cancel()
    }
}
