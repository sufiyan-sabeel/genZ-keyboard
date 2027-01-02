package com.genz.keyboard.voiceflow

import com.genz.keyboard.tr
import com.genz.keyboard.voiceflow.tinyasr.TinyAsrNative

/**
 * Диагностика движка — по выбранному движку, а не «вообще».
 *
 * Скриншоты показали противоречие: при выбранном «Системном» движке страница писала
 * «whisper.cpp загружен» и «Модель Tiny не скачана». Здесь строки собираются только про тот
 * движок, который реально выбран, и чистые правила проверяются тестами.
 */
object VoiceDiagnostics {

    data class Row(
        /** Что это: библиотека, модель, инициализация, память, микрофон. */
        val kind: Kind,
        val ok: Boolean,
        val title: String,
        val detail: String?
    ) {
        enum class Kind { ENGINE, LIBRARY, MODEL, RECOGNIZER, MEMORY, MICROPHONE }
    }

    data class Input(
        val engine: VoiceEngineKind,
        val whisperLoaded: Boolean,
        val sherpaSupportedAbi: Boolean,
        val sherpaLoaded: Boolean,
        /** Название модели выбранного движка, null если движку модель не нужна. */
        val modelTitle: String?,
        val modelInstalled: Boolean,
        val memoryEnough: Boolean,
        val memoryRequiredMb: Long,
        val memoryAvailableMb: Long,
        val micGranted: Boolean,
        /** Что выберет Auto прямо сейчас: «sherpa-onnx · Moonshine Tiny» или null. */
        val autoPick: String? = null,
        /** Файлы модели TinyASR и silero_vad.onnx на месте. */
        val tinyAsrModel: Boolean = false
    )

    /** Строки для выбранного движка. Никаких строк про движки, которые не выбраны. */
    fun rows(input: Input): List<Row> {
        val out = mutableListOf<Row>()
        when (input.engine) {
            VoiceEngineKind.SYSTEM -> out += Row(
                Row.Kind.ENGINE, ok = true,
                title = tr("Системное распознавание"),
                detail = tr("Работает служба телефона: локально или в облаке — решает система")
            )
            VoiceEngineKind.CLOUD -> out += Row(
                Row.Kind.ENGINE, ok = true,
                title = tr("Облачное распознавание"),
                detail = tr("Звук уходит на сервер, который вы указали в настройках ИИ")
            )
            VoiceEngineKind.AUTO -> {
                val pick = input.autoPick
                out += Row(
                    Row.Kind.ENGINE, ok = pick != null,
                    title = if (pick != null) tr("Авто · {0}", pick) else tr("Авто · движок не выбран"),
                    detail = if (pick != null) tr("Этот движок выберется при нажатии на микрофон")
                    else tr("Скачайте модель: без неё диктовка не начнётся")
                )
                // модель Auto тоже показывает, какую именно
                out += Row(
                    Row.Kind.MODEL, ok = pick != null,
                    title = if (pick != null) tr("Готовый движок найден") else tr("Нет готового движка"),
                    detail = if (pick != null) tr("Установленные модели совместимы с языком и памятью")
                    else tr("Ни одна установленная модель не подходит")
                )
            }
            VoiceEngineKind.LOCAL -> {
                out += Row(
                    Row.Kind.LIBRARY, ok = input.whisperLoaded,
                    title = if (input.whisperLoaded) tr("whisper.cpp загружен") else tr("whisper.cpp недоступен"),
                    detail = if (input.whisperLoaded) tr("Нативная библиотека в этой сборке есть и загружается")
                    else tr("В этой сборке нет libgenzwhisper.so — локальное распознавание не заработает")
                )
                out += modelRow(input)
            }
            VoiceEngineKind.TINYASR -> {
                out += Row(
                    Row.Kind.LIBRARY, ok = TinyAsrNative.loaded,
                    title = if (TinyAsrNative.loaded) tr("TinyASR загружен") else tr("TinyASR недоступен"),
                    detail = if (TinyAsrNative.loaded) tr("Нативная библиотека TinyASR в этой сборке есть")
                    else tr("В этой сборке нет libgenztinyasr.so — движок не заработает")
                )
                out += Row(
                    Row.Kind.MODEL, ok = input.tinyAsrModel,
                    title = if (input.tinyAsrModel) tr("Модель TinyASR на месте") else tr("Модель TinyASR не скачана"),
                    detail = if (input.tinyAsrModel) tr("Файл модели и silero_vad.onnx лежат в приватной папке")
                    else tr("Скачайте модель TinyASR в настройках голоса")
                )
            }
            VoiceEngineKind.SHERPA -> {
                out += Row(
                    Row.Kind.LIBRARY, ok = input.sherpaSupportedAbi && input.sherpaLoaded,
                    title = when {
                        !input.sherpaSupportedAbi -> tr("sherpa-onnx недоступен на этом устройстве")
                        input.sherpaLoaded -> tr("sherpa-onnx загружен")
                        else -> tr("sherpa-onnx недоступен")
                    },
                    detail = when {
                        !input.sherpaSupportedAbi ->
                            tr("Библиотека собрана только для arm64 и armv7")
                        input.sherpaLoaded -> tr("Нативная библиотека sherpa-onnx есть в этой сборке и загружается")
                        else -> tr("В этой сборке нет библиотеки sherpa-onnx")
                    }
                )
                out += modelRow(input)
            }
        }

        // память и микрофон нужны любому локальному движку
        val local = input.engine == VoiceEngineKind.LOCAL || input.engine == VoiceEngineKind.SHERPA ||
            input.engine == VoiceEngineKind.AUTO
        if (local) {
            out += Row(
                Row.Kind.MEMORY, ok = input.memoryEnough,
                title = if (input.memoryEnough) tr("Памяти хватает") else tr("Памяти не хватает"),
                detail = tr("Нужно {0} МБ, свободно {1} МБ", input.memoryRequiredMb, input.memoryAvailableMb)
            )
        }
        out += Row(
            Row.Kind.MICROPHONE, ok = input.micGranted,
            title = if (input.micGranted) tr("Разрешение на микрофон есть") else tr("Разрешения на микрофон нет"),
            detail = null
        )
        return out
    }

    private fun modelRow(input: Input): Row {
        val title = input.modelTitle
        if (title == null) return Row(Row.Kind.MODEL, true, tr("Модель не требуется"), null)
        return Row(
            Row.Kind.MODEL, ok = input.modelInstalled,
            title = if (input.modelInstalled) tr("Модель «{0}» на месте", title)
            else tr("Модель «{0}» не скачана", title),
            detail = if (input.modelInstalled) tr("Файлы модели на месте")
            else tr("Откройте раздел модели выше и скачайте её")
        )
    }

    /** Итог одной фразой: готово к диктовке или нет. */
    fun summary(rows: List<Row>): String {
        val blocking = rows.filter { !it.ok && it.kind != Row.Kind.MICROPHONE }
        return when {
            blocking.isEmpty() -> tr("Готово к диктовке")
            blocking.any { it.kind == Row.Kind.MODEL } -> tr("Нужно скачать модель")
            blocking.any { it.kind == Row.Kind.LIBRARY } -> tr("Движок недоступен в этой сборке")
            blocking.any { it.kind == Row.Kind.MEMORY } -> tr("Не хватает памяти")
            else -> tr("Не готово")
        }
    }
}
