package com.genz.keyboard.voiceflow

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.genz.keyboard.AiKeys
import com.genz.keyboard.KeyboardSettings
import com.genz.keyboard.tr
import com.genz.keyboard.voiceflow.tinyasr.TinyAsrEngine
import com.genz.keyboard.voiceflow.tinyasr.TinyAsrStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Состояние и весь сценарий голосового ввода: запись → расшифровка → (необязательная) чистка →
 * проверка голосовых команд → текст на экране или сразу в поле.
 *
 * Контроллер не вставляет текст сам: клавиатура привязывается через [VoiceFlowHost], поэтому
 * вся работа с полем ввода (курсор, выделение, пароли) остаётся в одном месте — в KeyboardService.
 */
class VoiceFlowController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsProvider: () -> KeyboardSettings,

    /** Ключи ИИ для голосовой правки: тот же провайдер настроек, что и у чистки. */
    val aiKeys: () -> AiKeys = { AiKeys.of(settingsProvider()) },
    /** Слушатель смены фазы: сервис по нему обновляет панель и отпускает ресурсы. */
    private val onPhase: ((Phase) -> Unit)? = null
) {

    enum class Phase { IDLE, RECORDING, TRANSCRIBING, CLEANING, RESULT, ERROR }

    var config by mutableStateOf(VoiceFlowPrefs.read(context))
        private set

    /**
     * Privacy of the field being typed into. The keyboard service sets it before [arm] and [start];
     * see [VoiceFlowPrivacy] for what each mode allows.
     */
    var privacy: VoiceFlowPrivacy.Mode = VoiceFlowPrivacy.Mode.OPEN

    var phase by mutableStateOf(Phase.IDLE)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** Что распознал движок — до чистки. */
    var original by mutableStateOf("")
        private set

    /** Что получилось после чистки. */
    var cleaned by mutableStateOf("")
        private set

    private var draftState by mutableStateOf("")

    /** Текст в поле результата: пользователь может поправить перед вставкой. */
    var draft: String
        get() = draftState
        set(value) {
            draftState = value
            // черновик переживает и закрытие панели, и перезапуск клавиатуры — но не в инкогнито
            if (VoiceFlowPrivacy.allowsPersistence(privacy)) {
                VoiceFlowPrefs.saveDraft(context, VoiceFlowPrefs.Draft(value, original, cleaned))
            }
        }

    /** Показать исходную расшифровку вместо чистой. */
    var showOriginal by mutableStateOf(false)
        private set

    var progress by mutableFloatStateOf(0f)
        private set

    var status by mutableStateOf("")
        private set

    var engineLabel by mutableStateOf("")
        private set

    var cleanupNote by mutableStateOf<String?>(null)
        private set

    /** Перевод распознанного текста, если он запрошен в настройках. Показывается отдельно. */
    var translation by mutableStateOf<String?>(null)
        private set

    /** Почему «Авто» не смог выбрать движок — показывается в панели. */
    private var autoReason: String? = null

    /** Сколько символов вставила последняя диктовка — для «Отменить». */
    var lastInsertedLength by mutableIntStateOf(0)
        private set

    var lastInsertedText by mutableStateOf("")
        private set

    /** Есть что вернуть из истории (только когда «Помнить последнюю расшифровку» включено). */
    var hasHistory by mutableStateOf(false)
        private set

    /** Открыта панель истории расшифровок. */
    var showHistory by mutableStateOf(false)
        private set

    var historyItems by mutableStateOf<List<String>>(emptyList())
        private set

    val capture = AudioCapture(context)
    private var job: Job? = null

    /** Сколько ждём распознавание, прежде чем честно сказать, что не успели. */
    private val TRANSCRIBE_TIMEOUT_MS = 120_000L
    private var engine: SpeechEngine? = null
    private var lastAudio: SpeechAudio? = null
    private var languageTag: String = ""

    init {
        restoreDraft()
    }

    /**
     * Вернуть недописанный результат после перезапуска клавиатуры. Вставляем только на экран:
     * в поле ничего не пишется, поэтому задвоить текст невозможно.
     */
    private fun restoreDraft() {
        val saved = VoiceFlowPrefs.readDraft(context) ?: return
        original = saved.original
        cleaned = saved.cleaned
        draftState = saved.text
        phase = Phase.RESULT
        status = tr("Черновик восстановлен")
    }

    val recording: Boolean get() = phase == Phase.RECORDING

    /** Запись стоит на паузе: микрофон открыт, но в запись ничего не идёт. */
    val paused: Boolean get() = capture.paused

    /** Пауза и продолжение — только во время записи. */
    fun pause() {
        if (phase != Phase.RECORDING) return
        capture.paused = true
        status = tr("Пауза")
        VoiceFlowDiagnostics.log("record: paused", "ms=${capture.elapsedMs}")
    }

    fun resume() {
        if (phase != Phase.RECORDING) return
        capture.paused = false
        status = tr("Слушаю…")
        VoiceFlowDiagnostics.log("record: resumed", "ms=${capture.elapsedMs}")
    }
    val busy: Boolean get() = phase == Phase.TRANSCRIBING || phase == Phase.CLEANING
    val canUndo: Boolean get() = lastInsertedText.isNotEmpty()

    fun reloadConfig() {
        config = VoiceFlowPrefs.read(context)
    }

    /** Открыли голосовую панель: сбросить прошлый результат и показать, чем будем распознавать. */
    fun arm(languageTag: String) {
        this.languageTag = languageTag
        reloadConfig()
        // правки в поле результата и сама расшифровка переживают закрытие панели:
        // сбрасываем только ошибку и запись, а не то, что пользователь уже поправил руками
        if (phase != Phase.RECORDING && phase != Phase.RESULT) {
            phase = Phase.IDLE
            error = null
            original = ""
            cleaned = ""
            draft = ""
            cleanupNote = null
            progress = 0f
        }
        hasHistory = config.keepHistory && VoiceFlowPrefs.history(context).isNotEmpty()
        engineLabel = when (config.engine) {
            VoiceEngineKind.AUTO -> tr("Авто · {0}", autoLabel())
            VoiceEngineKind.SYSTEM -> tr("Системное распознавание")
            VoiceEngineKind.LOCAL -> tr("whisper.cpp · {0}", WhisperModelManager.byId(config.modelId).title)
            VoiceEngineKind.SHERPA -> tr("sherpa-onnx · {0}", SherpaModelManager.byId(config.sherpaModelId).title)
            VoiceEngineKind.TINYASR -> tr("TinyASR")
            VoiceEngineKind.CLOUD -> tr("Облако · {0}", cloudName())
        }
        status = blockedReason() ?: idleStatus()
    }

    /** Why this field does not allow dictation with the chosen engine, or null when it does. */
    private fun blockedReason(): String? = when {
        !VoiceFlowPrivacy.allowsRecording(privacy) -> tr("В поле пароля диктовка выключена")
        config.engine == VoiceEngineKind.CLOUD && !VoiceFlowPrivacy.allowsNetwork(privacy) ->
            tr("В режиме инкогнито облако выключено — выберите распознавание на телефоне")
        else -> null
    }

    private fun idleStatus(): String =
        when (config.engine) {
            VoiceEngineKind.AUTO -> autoReason ?: tr("Нажмите на микрофон: движок выберется сам")
            VoiceEngineKind.SYSTEM -> tr("Нажмите на микрофон и говорите")
            VoiceEngineKind.LOCAL -> tr("Нажмите на микрофон: запись не покидает телефон")
            VoiceEngineKind.SHERPA -> tr("Нажмите на микрофон: запись не покидает телефон")
            VoiceEngineKind.TINYASR -> tr("Нажмите на микрофон: запись не покидает телефон")
            VoiceEngineKind.CLOUD -> tr("Нажмите на микрофон: звук уйдёт в {0}", cloudName())
        }

    private fun autoLabel(): String = when {
        SherpaModelManager.installed(context, SherpaModelManager.byId(config.sherpaModelId)) ->
            SherpaModelManager.byId(config.sherpaModelId).title
        WhisperModelManager.installed(context, config.modelId) -> WhisperModelManager.byId(config.modelId).title
        else -> tr("нет модели")
    }

    private fun cloudName(): String {
        val keys = AiKeys.of(settingsProvider())
        return when {
            config.cloudBaseUrl.isNotBlank() -> tr("свой сервер")
            keys.openai.isNotBlank() -> "OpenAI"
            keys.groq.isNotBlank() -> "Groq"
            keys.custom.any { it.format == "openai" } -> tr("свой сервис")
            else -> tr("облако не настроено")
        }
    }

    fun start(languageTag: String) {
        // второе нажатие во время записи или распознавания не запускает вторую сессию
        if (phase == Phase.RECORDING || phase == Phase.TRANSCRIBING || phase == Phase.CLEANING) return
        this.languageTag = languageTag
        reloadConfig()
        error = null
        cleanupNote = null
        progress = 0f
        blockedReason()?.let {
            VoiceFlowDiagnostics.log("record: blocked", it)
            phase = Phase.ERROR
            error = it
            return
        }
        if (!capture.hasPermission()) {
            VoiceFlowDiagnostics.log("record: denied", "mic permission missing")
            phase = Phase.ERROR
            error = tr("Нужен доступ к микрофону")
            return
        }
        val e = engineFor()
        val reason = e?.notReadyReason()
        if (e != null && reason != null) {
            VoiceFlowDiagnostics.log("record: engine not ready", "engine=${e.id} reason=$reason")
            phase = Phase.ERROR
            error = reason
            return
        }
        val started = runCatching { capture.start(scope) }.getOrDefault(false)
        if (!started) {
            VoiceFlowDiagnostics.log("record: capture failed", "AudioRecord did not start")
            phase = Phase.ERROR
            error = tr("Микрофон занят другим приложением")
            return
        }
        phase = Phase.RECORDING
        status = tr("Говорите…")
        // без этой строки не понять, нажимали ли микрофон вообще
        VoiceFlowDiagnostics.log(
            "record: start",
            "engine=${e?.id ?: "none"} lang=$languageTag mode=${config.recordingMode} rambler=${config.ramblerMode}"
        )
    }

    fun stopAndTranscribe() {
        if (phase != Phase.RECORDING) return
        val audio = capture.stop()
        if (audio == null || audio.durationMs < 400L) {
            phase = Phase.ERROR
            error = tr("Слишком короткая запись — нажмите и говорите чуть дольше")
            return
        }
        lastAudio = audio
        transcribe(audio)
    }

    fun cancel() {
        job?.cancel()
        job = null
        engine?.cancel()
        engine?.release()
        engine = null
        if (phase == Phase.RECORDING) capture.cancel()
        showHistory = false
        phase = Phase.IDLE
        progress = 0f
        status = tr("Отменено")
    }

    fun retry() {
        val audio = lastAudio
        if (audio == null) {
            phase = Phase.IDLE
            return
        }
        transcribe(audio)
    }

    /** Вставить то, что сейчас в поле результата (с учётом правок пользователя). */
    fun insert() {
        // отменённый или устаревший результат не должен попасть в поле
        if (job?.isActive == true) return
        if (phase != Phase.RESULT) return
        val text = draft.trim()
        if (text.isEmpty()) {
            phase = Phase.IDLE
            return
        }
        val bound = VoiceFlowHost.canInsert()
        val inserted = VoiceFlowHost.insert(text)
        if (!bound) VoiceFlowDiagnostics.log("insert: no binding", "keyboard service never bound the inserter")
        VoiceFlowDiagnostics.log("insert", if (inserted) "ok chars=${text.length}" else "refused by field")
        if (!inserted) {
            // поле не приняло текст: не врём «вставлено» и не теряем расшифровку
            phase = Phase.RESULT
            error = tr("Поле ввода не приняло текст. Скопируйте его кнопкой «Копировать»")
            return
        }
        VoiceFlowPrefs.clearDraft(context)
        lastInsertedText = text
        lastInsertedLength = text.length
        if (config.keepHistory) VoiceFlowPrefs.write(context, config)
        phase = Phase.IDLE
        status = tr("Вставлено")
    }

    fun undoLastInsert() {
        if (!canUndo) return
        VoiceFlowHost.command(VoiceCommands.Action.UNDO)
        lastInsertedText = ""
        lastInsertedLength = 0
    }

    fun openHistory() {
        historyItems = VoiceFlowPrefs.history(context)
        hasHistory = config.keepHistory && historyItems.isNotEmpty()
        showHistory = true
    }

    fun closeHistory() {
        showHistory = false
    }

    /** Очистить историю прямо из панели (настройка при этом остаётся включённой). */
    fun clearHistory() {
        VoiceFlowPrefs.clearHistory(context)
        historyItems = emptyList()
        hasHistory = false
        showHistory = false
        status = tr("История очищена")
    }

    /** Выбрать запись из истории: она попадает на экран результата, но не в поле. */
    fun restoreFrom(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        original = clean
        cleaned = clean
        draft = clean
        showOriginal = false
        cleanupNote = null
        error = null
        showHistory = false
        phase = Phase.RESULT
        status = tr("Из истории")
    }

    /** Вернуть последнюю расшифровку из истории в поле результата. */
    fun restoreLast() {
        val last = VoiceFlowPrefs.history(context).firstOrNull() ?: return
        original = last
        cleaned = last
        draft = last
        showOriginal = false
        cleanupNote = null
        error = null
        phase = Phase.RESULT
        status = tr("Последняя расшифровка")
    }

    fun toggleOriginal() {
        showOriginal = !showOriginal
        draft = if (showOriginal) original else cleaned
    }

    fun copyDraft() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        runCatching { cm.setPrimaryClip(ClipData.newPlainText("GenZ Keyboard", draft)) }
        status = tr("Скопировано")
    }

    fun reset() {
        job?.cancel()
        job = null
        phase = Phase.IDLE
        original = ""
        cleaned = ""
        draftState = ""
        error = null
        cleanupNote = null
        progress = 0f
        showHistory = false
        VoiceFlowPrefs.clearDraft(context)
    }

    private fun engineFor(): SpeechEngine? = when (config.engine) {
        VoiceEngineKind.SYSTEM -> null
        VoiceEngineKind.LOCAL -> WhisperEngine(context, config.modelId)
        VoiceEngineKind.SHERPA -> SherpaSpeechEngine(context, config.sherpaModelId)
        VoiceEngineKind.TINYASR -> TinyAsrEngine(
            context,
            TinyAsrStore.modelFile(context),
            TinyAsrStore.vadFile(context),
            config.languageTag
        )
        VoiceEngineKind.CLOUD -> CloudSpeechEngine(AiKeys.of(settingsProvider()), config.cloudBaseUrl, config.cloudModel)
        VoiceEngineKind.AUTO -> autoEngine()
    }

    /** «Авто»: первый движок с установленной моделью и достаточной памятью. Ничего не скачивает. */
    private fun autoEngine(): SpeechEngine? {
        val candidates = buildList {
            val lang = languageTag.substringBefore('-').lowercase()
            SherpaModelManager.CATALOG.forEach { m ->
                add(EngineAutoSelect.Candidate(
                    VoiceEngineKind.SHERPA, m.id,
                    SherpaModelManager.installed(context, m),
                    SherpaMemory.check(context, m).enough,
                    supportsLanguage = lang.isBlank() || lang in m.languageCodes,
                    supportedAbi = SherpaNative.supportedAbi
                ))
            }
            WhisperModelManager.CATALOG.forEach { m ->
                add(EngineAutoSelect.Candidate(
                    VoiceEngineKind.LOCAL, m.id,
                    WhisperModelManager.installed(context, m.id),
                    WhisperModelManager.memoryCheck(context, m).enough,
                    // whisper.cpp многоязычный во всех размерах
                    supportsLanguage = true,
                    supportedAbi = true
                ))
            }
        }
        val chosen = EngineAutoSelect.choose(candidates) ?: run {
            autoReason = EngineAutoSelect.explain(candidates)
            return null
        }
        autoReason = null
        return when (chosen.engine) {
            VoiceEngineKind.SHERPA -> SherpaSpeechEngine(context, chosen.modelId)
            VoiceEngineKind.LOCAL -> WhisperEngine(context, chosen.modelId)
            else -> null
        }
    }

    private fun transcribe(audio: SpeechAudio) {
        // повтор (retry) может прийти уже в другом поле: проверяем заново
        blockedReason()?.let {
            VoiceFlowDiagnostics.log("record: blocked", it)
            phase = Phase.ERROR
            error = it
            return
        }
        val e = engineFor() ?: run {
            phase = Phase.ERROR
            error = tr("Выбранный движок не умеет работать с записью")
            VoiceFlowDiagnostics.log("transcribe: no engine", "kind=${config.engine.id}")
            return
        }
        VoiceFlowDiagnostics.log(
            "transcribe: start",
            "engine=${e.id} model=${if (e.id == "local") config.modelId else config.sherpaModelId} " +
                "seconds=${"%.1f".format(audio.samples.size / 16000f)}"
        )
        engine?.release()
        engine = e
        phase = Phase.TRANSCRIBING
        progress = 0f
        status = tr("Распознаю…")
        job?.cancel()
        job = scope.launch {
            try {
                VoiceFlowDiagnostics.log(
                    "audio: captured",
                    "ms=${audio.durationMs} samples=${audio.samples.size} rate=${audio.sampleRate} peak=${"%.2f".format(audio.peakLevel())}"
                )
                val startedAt = android.os.SystemClock.elapsedRealtime()
                val raw = withTimeout(TRANSCRIBE_TIMEOUT_MS) {
                    e.transcribe(audio, languageTag) { p -> progress = p * 0.8f }
                }
                VoiceFlowDiagnostics.log(
                    "transcribe: done",
                    "engine=${e.id} ms=${android.os.SystemClock.elapsedRealtime() - startedAt} chars=${raw.length}"
                )
                original = raw
                phase = Phase.CLEANING
                status = tr("Привожу текст в порядок…")
                // режим и тон берутся из настроек; приватность может понизить режим до чистки
                val preset = RamblerPreset.resolve(config)
                val request = EnhanceRequest(
                    mode = if (VoiceFlowPrivacy.effectiveCleanup(privacy, config.cleanup) == CleanupMode.OFF)
                        EnhanceMode.ORIGINAL else EnhanceMode.from(config.enhanceMode),
                    tone = WritingTone.from(config.tone),
                    sourceLanguage = languageTag.substringBefore('-').lowercase(),
                    targetLanguage = config.translateTo.takeIf { it.isNotBlank() },
                    exact = preset.exact,
                    naturalPunctuation = preset.naturalPunctuation,
                    spokenPunctuation = preset.spokenPunctuation
                )
                val res = VoiceFlowCleanup.enhance(context, raw, request, AiKeys.of(settingsProvider()))
                VoiceFlowDiagnostics.log(
                    "enhance: done",
                    "mode=${request.mode.id} exact=${request.exact} ai=${res.usedAi} changed=${res.enhanced != raw} chars=${res.enhanced.length}"
                )
                cleaned = res.enhanced
                translation = res.translated
                cleanupNote = res.note ?: res.error
                progress = 1f

                // команда в конце фразы исполняется сразу, остальное показываем на проверку
                val cmd = VoiceCommands.detect(cleaned, config.commands)
                if (cmd.action != null) {
                    val head = cmd.text.trim()
                    if (head.isNotEmpty()) VoiceFlowHost.insert(head)
                    VoiceFlowHost.command(cmd.action)
                    lastInsertedText = head
                    lastInsertedLength = head.length
                    phase = Phase.IDLE
                    status = tr("Команда выполнена")
                    return@launch
                }
                draft = cleaned
                showOriginal = false
                if (config.keepHistory && VoiceFlowPrivacy.allowsPersistence(privacy)) {
                    VoiceFlowPrefs.addHistory(context, cleaned)
                    hasHistory = true
                }
                phase = Phase.RESULT
                status = tr("Проверьте и вставьте")
            } catch (c: CancellationException) {
                throw c
            } catch (v: VoiceFlowException) {
                if (v.kind == VoiceFlowException.Kind.CANCELLED) {
                    phase = Phase.IDLE
                    return@launch
                }
                phase = Phase.ERROR
                error = v.message ?: tr("Распознавание не удалось")
            } catch (o: OutOfMemoryError) {
                // не хватило памяти на распознавание: движок освобождаем, клавиатура продолжает работать
                engine?.release()
                engine = null
                phase = Phase.ERROR
                error = tr("Не хватает памяти для распознавания. Возьмите модель поменьше в настройках")
            } catch (t: Throwable) {
                VoiceFlowDiagnostics.log("transcribe: error", "${t.javaClass.simpleName}: ${t.message}")
                phase = Phase.ERROR
                error = t.message ?: tr("Распознавание не удалось")
            } finally {
                progress = 0f
            }
        }
    }

    fun release() {
        job?.cancel()
        job = null
        capture.cancel()
        engine?.release()
        engine = null
    }
}
