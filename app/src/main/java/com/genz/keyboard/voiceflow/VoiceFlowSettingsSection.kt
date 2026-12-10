package com.genz.keyboard.voiceflow

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.genz.keyboard.ActionItem
import com.genz.keyboard.ChoiceItem
import com.genz.keyboard.SettingsSection
import com.genz.keyboard.ToggleItem
import com.genz.keyboard.tr
import kotlinx.coroutines.launch

/**
 * Настройки голосового ввода. Читает и пишет свой файл настроек (VoiceFlowPrefs), поэтому
 * остальные настройки клавиатуры остаются нетронутыми.
 */
@Composable
internal fun VoiceFlowSettingsSection(settings: com.genz.keyboard.KeyboardSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cfg by remember { mutableStateOf(VoiceFlowPrefs.read(context)) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    fun save(next: VoiceFlowConfig) {
        VoiceFlowPrefs.write(context, next)
        cfg = next
    }

    SettingsSection(tr("Голос (VoiceFlow)")) {
        ChoiceItem(
            Icons.Rounded.Mic,
            "Чем распознавать речь",
            "Системное — то, что установлено на телефоне. На телефоне — whisper.cpp без интернета. Облако — ключ ИИ",
            listOf(
                VoiceEngineKind.SYSTEM.id to tr("Системное"),
                VoiceEngineKind.LOCAL.id to tr("На телефоне"),
                VoiceEngineKind.CLOUD.id to tr("Облако")
            ),
            cfg.engine.id
        ) { id -> save(cfg.copy(engine = VoiceEngineKind.from(id))) }

        if (cfg.engine == VoiceEngineKind.LOCAL) {
            ChoiceItem(
                Icons.Rounded.CloudDownload,
                "Модель распознавания",
                "Больше модель — точнее и медленнее. Скачивается один раз",
                WhisperModelManager.CATALOG.map { it.id to "${it.title} · ${it.sizeMb} МБ" },
                cfg.modelId
            ) { id -> save(cfg.copy(modelId = id)) }

            val model = WhisperModelManager.byId(cfg.modelId)
            val installed = WhisperModelManager.installed(context, cfg.modelId)
            // предупреждаем до скачивания, а не после падения нативной библиотеки
            val memory = WhisperModelManager.memoryCheck(context, model)
            if (!memory.enough) {
                ActionItem(
                    Icons.Rounded.Memory,
                    tr("Недостаточно памяти"),
                    memory.reason,
                    onClick = {}
                )
            }
            if (!installed) {
                ActionItem(
                    Icons.Rounded.CloudDownload,
                    if (downloading == model.id) tr("Скачиваю… {0}%", (downloadProgress * 100).toInt())
                    else tr("Скачать модель «{0}»", model.title),
                    model.hint,
                    onClick = {
                        if (downloading != null) return@ActionItem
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
                                Toast.makeText(
                                    context,
                                    e.message ?: tr("Не удалось скачать модель"),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            // перечитываем: панель покажет «скачана» без ручной перезагрузки экрана
                            cfg = VoiceFlowPrefs.read(context)
                        }
                    }
                )
            } else {
                ActionItem(
                    Icons.Rounded.Delete,
                    tr("Модель «{0}» скачана", model.title),
                    tr("Занято {0} МБ. Удалить можно в любой момент", model.sizeMb),
                    onClick = {
                        WhisperModelManager.delete(context, cfg.modelId)
                        cfg = VoiceFlowPrefs.read(context)
                    }
                )
            }
        }

        ChoiceItem(
            Icons.Rounded.Spellcheck,
            "Чистка расшифровки",
            "Без чистки — как распознано. Без ИИ — убрать «э-э», повторы и поставить заглавные. ИИ — ещё и знаки, оговорки",
            listOf(
                CleanupMode.OFF.id to tr("Выкл"),
                CleanupMode.LOCAL.id to tr("Без ИИ"),
                CleanupMode.AI.id to tr("ИИ")
            ),
            cfg.cleanup.id
        ) { id -> save(cfg.copy(cleanup = CleanupMode.from(id))) }

        if (cfg.engine == VoiceEngineKind.CLOUD) {
            // ключ распознавания — это ключ ИИ-сервиса; показываем, чей он, и даём удалить
            val keys = com.genz.keyboard.AiKeys.of(settings)
            val provider = when {
                keys.openai.isNotBlank() -> "OpenAI" to "openai_key"
                keys.groq.isNotBlank() -> "Groq" to "groq_key"
                keys.custom.any { it.format == "openai" } -> tr("свой сервис") to ""
                else -> null
            }
            if (provider != null) {
                ActionItem(
                    Icons.Rounded.Delete,
                    tr("Удалить сохранённый ключ"),
                    tr("Сейчас используется ключ {0}. Ключ хранится зашифрованным и удаляется из настроек", provider.first),
                    onClick = {
                        if (provider.second.isNotEmpty()) {
                            com.genz.keyboard.KeyboardPrefs.edit(context) { remove(provider.second) }
                        } else {
                            com.genz.keyboard.KeyboardPrefs.edit(context) { remove("ai_custom") }
                        }
                        Toast.makeText(context, tr("Ключ удалён"), Toast.LENGTH_SHORT).show()
                        cfg = VoiceFlowPrefs.read(context)
                    }
                )
            } else {
                ActionItem(
                    Icons.Rounded.Delete,
                    tr("Ключ не задан"),
                    tr("Облачное распознавание включится, когда вы добавите ключ OpenAI или Groq в настройках ИИ"),
                    onClick = {}
                )
            }
        }

        ToggleItem(
            Icons.Rounded.RecordVoiceOver,
            "Голосовые команды",
            "«Точка», «новая строка», «удали предложение» — только когда команда стоит в конце фразы отдельно",
            cfg.commands
        ) { save(cfg.copy(commands = it)) }

        ToggleItem(
            Icons.Rounded.Translate,
            "Помнить последнюю расшифровку",
            "Хранить последние расшифровки в настройках телефона (до 20 штук), чтобы вернуть текст после вставки",
            cfg.keepHistory
        ) { on ->
            save(cfg.copy(keepHistory = on))
            if (!on) VoiceFlowPrefs.clearHistory(context)
        }

        val historyCount = remember(cfg.keepHistory, cfg.engine) { VoiceFlowPrefs.history(context).size }
        if (cfg.keepHistory && historyCount > 0) {
            ActionItem(
                Icons.Rounded.Delete,
                tr("Очистить историю расшифровок"),
                tr("Сейчас сохранено: {0}", historyCount),
                onClick = {
                    VoiceFlowPrefs.clearHistory(context)
                    cfg = VoiceFlowPrefs.read(context)
                }
            )
        }

    }
}
