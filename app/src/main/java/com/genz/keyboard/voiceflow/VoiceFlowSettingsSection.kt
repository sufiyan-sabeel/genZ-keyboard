package com.genz.keyboard.voiceflow

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.genz.keyboard.ActionItem
import com.genz.keyboard.AiFix
import com.genz.keyboard.AiKeys
import com.genz.keyboard.ChoiceItem
import com.genz.keyboard.KeyboardPrefs
import com.genz.keyboard.KeyboardSettings
import com.genz.keyboard.SettingsSection
import com.genz.keyboard.TextInputDialog
import com.genz.keyboard.ToggleItem
import com.genz.keyboard.hasMicPermission
import com.genz.keyboard.tr
import kotlinx.coroutines.launch

/**
 * Страница настроек VoiceFlow (Настройки → Голос (VoiceFlow)).
 *
 * Всё, что есть в голосовом вводе, настраивается здесь и переживает перезапуск: страница читает и
 * пишет собственный файл настроек [VoiceFlowPrefs], а не общий KeyboardSettings.
 */
@Composable
internal fun VoiceSettingsPage(settings: KeyboardSettings) {
    VoiceFlowSettingsSection(settings)
    VoicePrivacySection()
    VoiceDiagnosticsSection()
}

@Composable
internal fun VoiceFlowSettingsSection(settings: KeyboardSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cfg by remember { mutableStateOf(VoiceFlowPrefs.read(context)) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var urlDialog by remember { mutableStateOf(false) }
    var micGranted by remember { mutableStateOf(hasMicPermission(context)) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        if (!granted) Toast.makeText(context, tr("Микрофон не разрешён"), Toast.LENGTH_LONG).show()
    }

    fun save(next: VoiceFlowConfig) {
        VoiceFlowPrefs.write(context, next)
        cfg = next
    }

    SettingsSection(tr("GenZ VoiceFlow")) {
        ToggleItem(
            Icons.Rounded.Mic,
            "GenZ VoiceFlow",
            "Голосовая панель в клавиатуре: запись, расшифровка, проверка текста и вставка. Выключено — прежний системный голосовой ввод",
            cfg.enabled
        ) { save(cfg.copy(enabled = it)) }

        ActionItem(
            Icons.Rounded.Mic,
            if (micGranted) tr("Микрофон разрешён") else tr("Микрофон не разрешён"),
            if (micGranted) tr("Клавиатура может записывать голос, пока вы говорите")
            else tr("Нажмите, чтобы разрешить запись — без этого диктовка не работает"),
            onClick = { if (!micGranted) micLauncher.launch(android.Manifest.permission.RECORD_AUDIO) }
        )

        ChoiceItem(
            Icons.Rounded.Mic,
            "Чем распознавать речь",
            "Авто — первый движок с готовой моделью. sherpa-onnx и whisper.cpp работают без интернета. Облако — по ключу ИИ",
            listOf(
                VoiceEngineKind.AUTO.id to tr("Авто"),
                VoiceEngineKind.SHERPA.id to tr("sherpa-onnx"),
                VoiceEngineKind.LOCAL.id to tr("whisper.cpp"),
                VoiceEngineKind.SYSTEM.id to tr("Системное"),
                VoiceEngineKind.CLOUD.id to tr("Облако")
            ),
            cfg.engine.id
        ) { id -> save(cfg.copy(engine = VoiceEngineKind.from(id))) }

        ChoiceItem(
            Icons.Rounded.Translate,
            "Язык распознавания",
            "По умолчанию — язык клавиатуры",
            LANGUAGE_CHOICES,
            cfg.languageTag.ifBlank { "auto" }
        ) { id -> save(cfg.copy(languageTag = if (id == "auto") "" else id)) }
    }

    if (cfg.engine == VoiceEngineKind.LOCAL || cfg.engine == VoiceEngineKind.AUTO) {
        SettingsSection(tr("Модель на телефоне")) {
            val model = WhisperModelManager.byId(cfg.modelId)
            val installed = WhisperModelManager.installed(context, cfg.modelId)
            val memory = WhisperModelManager.memoryCheck(context, model)

            ChoiceItem(
                Icons.Rounded.CloudDownload,
                "Модель распознавания",
                "Больше модель — точнее и медленнее. Скачивается один раз",
                WhisperModelManager.CATALOG.map { it.id to "${it.title} · ${it.sizeMb} МБ" },
                cfg.modelId
            ) { id -> save(cfg.copy(modelId = id)) }

            if (!memory.enough) {
                ActionItem(Icons.Rounded.Memory, tr("Недостаточно памяти"), memory.reason, onClick = {})
            }

            if (downloading == model.id) {
                ActionItem(
                    Icons.Rounded.CloudDownload,
                    tr("Скачиваю… {0}%", (downloadProgress * 100).toInt()),
                    tr("Файл проверяется по SHA-256 после загрузки"),
                    onClick = {}
                )
            } else if (!installed) {
                ActionItem(
                    Icons.Rounded.CloudDownload,
                    tr("Скачать модель «{0}»", model.title),
                    model.hint,
                    onClick = {
                        val storage = WhisperModelManager.storageCheck(context, model)
                        if (storage != null) {
                            Toast.makeText(context, storage, Toast.LENGTH_LONG).show()
                            return@ActionItem
                        }
                        downloading = model.id
                        downloadProgress = 0f
                        scope.launch {
                            val result = runCatching {
                                WhisperModelManager.download(context, model) { p -> downloadProgress = p }
                            }
                            downloading = null
                            downloadProgress = 0f
                            result.exceptionOrNull()?.let { e ->
                                Toast.makeText(context, e.message ?: tr("Не удалось скачать модель"), Toast.LENGTH_LONG).show()
                            }
                            cfg = VoiceFlowPrefs.read(context)
                        }
                    }
                )
            } else {
                ActionItem(
                    Icons.Rounded.Delete,
                    tr("Модель «{0}» скачана и проверена", model.title),
                    tr("Занято {0} МБ · SHA-256 совпал с ожидаемым. Нажмите, чтобы удалить", model.sizeMb),
                    onClick = {
                        WhisperModelManager.delete(context, cfg.modelId)
                        Toast.makeText(context, tr("Модель удалена"), Toast.LENGTH_SHORT).show()
                        cfg = VoiceFlowPrefs.read(context)
                    }
                )
            }
        }
    }

    SettingsSection(tr("Улучшение текста")) {
        ChoiceItem(
            Icons.Rounded.AutoFixHigh,
            "Режим",
            "Что делать с распознанным текстом. Чистка работает без ключа и без интернета",
            listOf(
                EnhanceMode.ORIGINAL.id to tr("Как распознано"),
                EnhanceMode.CLEAN.id to tr("Чистка на телефоне"),
                EnhanceMode.GRAMMAR.id to tr("ИИ: грамматика"),
                EnhanceMode.NATURAL.id to tr("ИИ: естественнее")
            ),
            cfg.enhanceMode
        ) { id -> save(cfg.copy(enhanceMode = id)) }

        if (EnhanceMode.from(cfg.enhanceMode) == EnhanceMode.GRAMMAR ||
            EnhanceMode.from(cfg.enhanceMode) == EnhanceMode.NATURAL
        ) {
            ChoiceItem(
                Icons.Rounded.RecordVoiceOver,
                "Тон",
                "Как звучит текст после ИИ",
                listOf(
                    WritingTone.NEUTRAL.id to tr("Нейтральный"),
                    WritingTone.CASUAL.id to tr("Дружелюбный"),
                    WritingTone.FORMAL.id to tr("Формальный"),
                    WritingTone.PROFESSIONAL.id to tr("Деловой"),
                    WritingTone.FRIENDLY.id to tr("Тёплый"),
                    WritingTone.CONCISE.id to tr("Короче")
                ),
                cfg.tone
            ) { id -> save(cfg.copy(tone = id)) }

            if (!AiFix.hasLlm(AiKeys.of(settings))) {
                ActionItem(
                    Icons.Rounded.Key,
                    tr("Нужен ключ ИИ"),
                    tr("Добавьте ключ OpenAI или Groq в настройках ИИ — без ключа останется чистка на телефоне"),
                    onClick = {}
                )
            }
        }

        ChoiceItem(
            Icons.Rounded.Translate,
            "Перевод",
            "Распознанный текст переводится отдельным запросом и показывается рядом с оригиналом",
            listOf(
                "" to tr("Не переводить"),
                "en" to "English",
                "hi" to "हिन्दी",
                "kn" to "ಕನ್ನಡ",
                "es" to "Español",
                "de" to "Deutsch",
                "fr" to "Français",
                "ru" to "Русский"
            ),
            cfg.translateTo
        ) { id -> save(cfg.copy(translateTo = id)) }

        if (cfg.translateTo.isNotBlank()) {
            ActionItem(
                Icons.Rounded.Info,
                tr("Перевод требует ИИ"),
                tr("Без ключа ИИ текст останется без перевода — чистка на телефоне продолжит работать"),
                onClick = {}
            )
        }
    }

    if (cfg.engine == VoiceEngineKind.SHERPA || cfg.engine == VoiceEngineKind.AUTO) {
        SettingsSection(tr("Модели sherpa-onnx")) {
            val model = SherpaModelManager.byId(cfg.sherpaModelId)
            val installed = SherpaModelManager.installed(context, model)
            val memory = SherpaMemory.check(context, model)

            ChoiceItem(
                Icons.Rounded.CloudDownload,
                "Модель sherpa-onnx",
                "Движок Phone Whisper. Только проверенные модели: их формат подтверждён",
                SherpaModelManager.CATALOG.map { it.id to "${it.title} · ${it.downloadMb} МБ · ${it.languages}" },
                cfg.sherpaModelId
            ) { id -> save(cfg.copy(sherpaModelId = id)) }

            if (!memory.enough) {
                ActionItem(Icons.Rounded.Memory, tr("Недостаточно памяти"), memory.reason, onClick = {})
            }

            when {
                downloading == model.id -> ActionItem(
                    Icons.Rounded.CloudDownload,
                    tr("Скачиваю… {0}%", (downloadProgress * 100).toInt()),
                    tr("После загрузки архив распаковывается в память приложения"),
                    onClick = {}
                )
                !installed -> ActionItem(
                    Icons.Rounded.CloudDownload,
                    tr("Скачать модель «{0}»", model.title),
                    "${model.hint} · ${model.downloadMb} МБ",
                    onClick = {
                        val storage = SherpaModelManager.storageCheck(context, model)
                        if (storage != null) {
                            Toast.makeText(context, storage, Toast.LENGTH_LONG).show()
                            return@ActionItem
                        }
                        downloading = model.id
                        downloadProgress = 0f
                        scope.launch {
                            val result = runCatching {
                                SherpaModelManager.download(context, model) { p -> downloadProgress = p }
                            }
                            downloading = null
                            downloadProgress = 0f
                            result.exceptionOrNull()?.let { e ->
                                Toast.makeText(context, e.message ?: tr("Не удалось скачать модель"), Toast.LENGTH_LONG).show()
                            }
                            cfg = VoiceFlowPrefs.read(context)
                        }
                    }
                )
                else -> ActionItem(
                    Icons.Rounded.Delete,
                    tr("Модель «{0}» скачана", model.title),
                    tr("Занято {0} МБ. Нажмите, чтобы удалить", model.diskMb),
                    onClick = {
                        SherpaModelManager.delete(context, model)
                        Toast.makeText(context, tr("Модель удалена"), Toast.LENGTH_SHORT).show()
                        cfg = VoiceFlowPrefs.read(context)
                    }
                )
            }
        }
    }

    if (cfg.engine == VoiceEngineKind.CLOUD) {
        SettingsSection(tr("Облачное распознавание")) {
            val keys = AiKeys.of(settings)
            val provider = when {
                keys.openai.isNotBlank() -> "OpenAI" to "openai_key"
                keys.groq.isNotBlank() -> "Groq" to "groq_key"
                keys.custom.any { it.format == "openai" } -> tr("свой сервис") to ""
                else -> null
            }
            if (provider != null) {
                ActionItem(
                    Icons.Rounded.Delete,
                    tr("Ключ {0} сохранён", provider.first),
                    tr("Хранится зашифрованным (Android Keystore). Нажмите, чтобы удалить"),
                    onClick = {
                        if (provider.second.isNotEmpty()) {
                            KeyboardPrefs.edit(context) { remove(provider.second) }
                        } else {
                            KeyboardPrefs.edit(context) { remove("ai_custom") }
                        }
                        Toast.makeText(context, tr("Ключ удалён"), Toast.LENGTH_SHORT).show()
                        cfg = VoiceFlowPrefs.read(context)
                    }
                )
            } else {
                ActionItem(
                    Icons.Rounded.Delete,
                    tr("Ключ не задан"),
                    tr("Добавьте ключ OpenAI или Groq в настройках ИИ — облако включится само"),
                    onClick = {}
                )
            }
            ActionItem(
                Icons.Rounded.CloudDownload,
                tr("Адрес сервиса"),
                cfg.cloudBaseUrl.ifBlank { tr("По умолчанию — адрес выбранного ИИ-сервиса") },
                onClick = { urlDialog = true }
            )
            ActionItem(
                Icons.Rounded.Translate,
                tr("Модель распознавания"),
                cfg.cloudModel,
                onClick = {}
            )
        }
    }

    SettingsSection(tr("Текст и команды")) {
        ChoiceItem(
            Icons.Rounded.Spellcheck,
            "Чистка расшифровки",
            "Без чистки — как распознано. Без ИИ — убрать «э-э» и повторы. ИИ — ещё и знаки, оговорки",
            listOf(
                CleanupMode.OFF.id to tr("Выкл"),
                CleanupMode.LOCAL.id to tr("Без ИИ"),
                CleanupMode.AI.id to tr("ИИ")
            ),
            cfg.cleanup.id
        ) { id -> save(cfg.copy(cleanup = CleanupMode.from(id))) }

        ToggleItem(
            Icons.Rounded.RecordVoiceOver,
            "Голосовые команды",
            "«Точка», «новая строка», «удали предложение» — только когда команда стоит в конце фразы отдельно",
            cfg.commands
        ) { save(cfg.copy(commands = it)) }
    }

    SettingsSection(tr("История")) {
        ToggleItem(
            Icons.Rounded.Translate,
            "Помнить последние расшифровки",
            "Хранить до 20 последних расшифровок на телефоне, чтобы вернуть текст после вставки",
            cfg.keepHistory
        ) { on ->
            save(cfg.copy(keepHistory = on))
            if (!on) VoiceFlowPrefs.clearHistory(context)
        }

        val historyCount = remember(cfg.keepHistory) { VoiceFlowPrefs.history(context).size }
        if (cfg.keepHistory) {
            ActionItem(
                Icons.Rounded.Delete,
                tr("Очистить историю"),
                if (historyCount == 0) tr("История пуста") else tr("Сейчас сохранено: {0}", historyCount),
                onClick = {
                    VoiceFlowPrefs.clearHistory(context)
                    Toast.makeText(context, tr("История очищена"), Toast.LENGTH_SHORT).show()
                    cfg = VoiceFlowPrefs.read(context)
                }
            )
        }
    }

    if (urlDialog) {
        TextInputDialog(
            tr("Адрес сервиса распознавания"),
            cfg.cloudBaseUrl,
            "https://api.openai.com/v1",
            onDismiss = { urlDialog = false }
        ) { value ->
            save(cfg.copy(cloudBaseUrl = value.trim()))
            urlDialog = false
        }
    }
}

@Composable
private fun VoicePrivacySection() {
    SettingsSection(tr("Приватность")) {
        ActionItem(
            Icons.Rounded.PrivacyTip,
            tr("Звук не покидает телефон"),
            tr("В режиме «На телефоне» запись обрабатывается whisper.cpp на устройстве. В облако звук уходит только если вы сами выбрали «Облако»"),
            onClick = {}
        )
        ActionItem(
            Icons.Rounded.PrivacyTip,
            tr("Записи не сохраняются"),
            tr("Аудио живёт в памяти до конца расшифровки и никогда не пишется в файлы. В истории хранится только текст"),
            onClick = {}
        )
    }
}

@Composable
private fun VoiceDiagnosticsSection() {
    val context = LocalContext.current
    val cfg = remember { VoiceFlowPrefs.read(context) }
    val mic = hasMicPermission(context)

    SettingsSection(tr("Диагностика")) {
        val engine = VoiceEngineKind.from(cfg.engine)
        val sherpaModel = SherpaModelManager.byId(cfg.sherpaModelId)
        val whisperModel = WhisperModelManager.byId(cfg.modelId)
        val diag = VoiceDiagnostics.rows(
            VoiceDiagnostics.Input(
                engine = engine,
                whisperLoaded = WhisperNative.loaded,
                sherpaSupportedAbi = SherpaNative.supportedAbi,
                sherpaLoaded = SherpaNative.loaded,
                modelTitle = when (engine) {
                    VoiceEngineKind.LOCAL -> whisperModel.title
                    VoiceEngineKind.SHERPA -> sherpaModel.title
                    VoiceEngineKind.AUTO -> if (SherpaModelManager.installed(context, sherpaModel)) sherpaModel.title
                    else whisperModel.title
                    else -> null
                },
                modelInstalled = when (engine) {
                    VoiceEngineKind.LOCAL -> WhisperModelManager.installed(context, cfg.modelId)
                    VoiceEngineKind.SHERPA -> SherpaModelManager.installed(context, sherpaModel)
                    VoiceEngineKind.AUTO -> SherpaModelManager.installed(context, sherpaModel) ||
                        WhisperModelManager.installed(context, cfg.modelId)
                    else -> true
                },
                memoryEnough = if (engine == VoiceEngineKind.SHERPA) SherpaMemory.check(context, sherpaModel).enough
                else WhisperModelManager.memoryCheck(context, whisperModel).enough,
                memoryRequiredMb = (if (engine == VoiceEngineKind.SHERPA) SherpaModelManager.requiredBytesFor(sherpaModel)
                else 0L) / (1024 * 1024),
                memoryAvailableMb = run {
                    val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                    val info = android.app.ActivityManager.MemoryInfo()
                    am?.getMemoryInfo(info)
                    (info.availMem) / (1024 * 1024)
                },
                micGranted = mic
            )
        )
        diag.forEach { row ->
            ActionItem(
                icon = when (row.kind) {
                    VoiceDiagnostics.Row.Kind.LIBRARY -> Icons.Rounded.Troubleshoot
                    VoiceDiagnostics.Row.Kind.MODEL -> Icons.Rounded.CloudDownload
                    VoiceDiagnostics.Row.Kind.MEMORY -> Icons.Rounded.Memory
                    VoiceDiagnostics.Row.Kind.MICROPHONE -> Icons.Rounded.Mic
                    else -> Icons.Rounded.Info
                },
                title = row.title,
                subtitle = row.detail,
                onClick = {},
                interactive = false
            )
        }
        ActionItem(
            Icons.Rounded.CheckCircle,
            VoiceDiagnostics.summary(diag),
            null,
            onClick = {},
            interactive = false
        )
    }


/** Языки, которые реально имеет смысл предлагать: остальное — язык клавиатуры. */
private val LANGUAGE_CHOICES: List<Pair<String, String>> = listOf(
    "auto" to "Как на клавиатуре",
    "ru-RU" to "Русский",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "hi-IN" to "हिन्दी",
    "es-ES" to "Español",
    "de-DE" to "Deutsch",
    "fr-FR" to "Français",
    "uk-UA" to "Українська",
    "tr-TR" to "Türkçe"
)
