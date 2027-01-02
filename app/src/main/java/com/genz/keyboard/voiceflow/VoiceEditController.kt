package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.AiFix
import com.genz.keyboard.AiKeys
import com.genz.keyboard.AiTask
import com.genz.keyboard.tr

/**
 * Голосовая правка выделенного текста — по мотивам Notype Edit Mode.
 *
 * Отдельный контроллер: выделенный текст и сказанная инструкция живут раздельно, замена
 * происходит только после подтверждения пользователя. Никакой автоматической перезаписи.
 */
enum class EditOperation(val id: String) {
    SHORTER("shorter"),
    LONGER("longer"),
    FIX_GRAMMAR("grammar"),
    PROFESSIONAL("professional"),
    FRIENDLY("friendly"),
    BULLETS("bullets"),
    NUMBERED("numbered"),
    SUMMARIZE("summarize"),
    TRANSLATE("translate"),
    CLARITY("clarity"),
    REWRITE("rewrite");

    companion object {
        fun from(id: String?): EditOperation = entries.firstOrNull { it.id == id } ?: REWRITE
    }
}

/** Что просили и что выделено. Поля раздельные намеренно. */
data class EditRequest(
    val selected: String,
    val operation: EditOperation,
    val spokenInstruction: String = "",
    val sourceLanguage: String = "en",
    val targetLanguage: String? = null
)

data class EditResult(
    val original: String,
    val edited: String,
    val operation: EditOperation,
    val usedAi: Boolean,
    val error: String? = null
) {
    val changed: Boolean get() = edited.isNotBlank() && edited != original
    /** Заменять имеет смысл только то, что реально изменилось. */
    val canReplace: Boolean get() = usedAi && changed && error == null
}

object VoiceEditEngine {

    /** Предел выделенного текста: больше провайдер всё равно не переварит за разумное время. */
    const val MAX_SELECTION_CHARS = 4000

    /** Инструкция для модели. Чистая функция — покрыта тестами. */
    fun instructionFor(request: EditRequest): String {
        val base = when (request.operation) {
            EditOperation.SHORTER -> "Rewrite the text to be noticeably shorter. Keep every important point and the meaning."
            EditOperation.LONGER -> "Expand the text with more detail while keeping the same meaning and facts. Do not invent new facts."
            EditOperation.FIX_GRAMMAR -> "Correct spelling, grammar and punctuation. Do not change the meaning or the facts."
            EditOperation.PROFESSIONAL -> "Rewrite the text in a professional, polite business tone. Keep every fact."
            EditOperation.FRIENDLY -> "Rewrite the text in a warm, friendly tone. Keep every fact."
            EditOperation.BULLETS -> "Convert the text into a bulleted list. Keep every point. Output only the list."
            EditOperation.NUMBERED -> "Convert the text into a numbered list. Keep every point. Output only the list."
            EditOperation.SUMMARIZE -> "Summarize the text in a few sentences, keeping the key facts."
            EditOperation.TRANSLATE ->
                "Translate the text into ${request.targetLanguage?.let { VoiceFlowTextEnhancer.languageName(it) } ?: "English"}. Output only the translation."
            EditOperation.CLARITY -> "Rewrite the text so it is clearer and easier to read. Keep the meaning."
            EditOperation.REWRITE -> "Rewrite the text in different words while preserving the meaning exactly."
        }
        val spoken = request.spokenInstruction.trim()
        return if (spoken.isEmpty()) base else "$base The user also asked: $spoken"
    }

    /**
     * Разбор сказанной инструкции в операцию. Работает по ключевым словам в двух языках:
     * люди говорят «сделай короче» или «make it shorter» — оба варианта должны работать.
     */
    fun operationFor(spoken: String): EditOperation {
        val t = spoken.lowercase()
        return when {
            listOf("bullet", "маркирован", "списк", "список").any { it in t } && listOf("нумер", "numbered", "номер").any { it in t } ->
                EditOperation.NUMBERED
            listOf("bullet", "маркирован", "списк", "список").any { it in t } -> EditOperation.BULLETS
            listOf("номер", "numbered", "нумерован").any { it in t } -> EditOperation.NUMBERED
            listOf("summar", "кратк", "суть", "резюме").any { it in t } -> EditOperation.SUMMARIZE
            listOf("translat", "перевед", "перевести").any { it in t } -> EditOperation.TRANSLATE
            listOf("professional", "делов", "официальн").any { it in t } -> EditOperation.PROFESSIONAL
            listOf("friend", "дружелюб", "тепл").any { it in t } -> EditOperation.FRIENDLY
            listOf("longer", "подробн", "длинн", "раскрой").any { it in t } -> EditOperation.LONGER
            listOf("shorter", "короче", "сократ", "коротк").any { it in t } -> EditOperation.SHORTER
            listOf("grammar", "граммат", "исправ", "fix").any { it in t } -> EditOperation.FIX_GRAMMAR
            listOf("clear", "понятн", "ясн").any { it in t } -> EditOperation.CLARITY
            else -> EditOperation.REWRITE
        }
    }

    /**
     * Применить операцию. Провайдер передаётся параметром, поэтому движок проверяется без сети
     * и без Android.
     */
    suspend fun apply(
        request: EditRequest,
        hasLlm: Boolean,
        aiCall: suspend (instruction: String, text: String) -> Result<String>
    ): EditResult {
        val selected = request.selected.trim()
        if (selected.isEmpty()) {
            return EditResult(request.selected, request.selected, request.operation, false, tr("Нет выделенного текста"))
        }
        // Слишком длинный кусок не отправляем: провайдер его отклонит, а пользователь не поймёт почему.
        if (selected.length > MAX_SELECTION_CHARS) {
            return EditResult(
                selected, selected, request.operation, false,
                tr("Слишком длинный выделенный текст: {0} знаков, предел {1}", selected.length, MAX_SELECTION_CHARS)
            )
        }
        if (!hasLlm) {
            return EditResult(selected, selected, request.operation, false, tr("Нужен ключ ИИ для голосовой правки"))
        }
        val instruction = instructionFor(request)
        val out = try {
            aiCall(instruction, selected)
        } catch (c: kotlinx.coroutines.CancellationException) {
            // отмена — не ошибка провайдера, её нельзя превращать в текст ошибки
            throw c
        }
        // Ответ провайдера может прийти и как отмена внутри Result — тогда тоже пробрасываем
        out.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
        val text = out.getOrNull()?.let { VoiceFlowTextEnhancer.sanitize(it) }
        if (text.isNullOrBlank()) {
            return EditResult(
                selected, selected, request.operation, false,
                out.exceptionOrNull()?.message ?: tr("ИИ не ответил")
            )
        }
        return EditResult(selected, text, request.operation, true)
    }

    /** Сборка запроса из сказанной фразы. */
    fun requestFor(selected: String, spoken: String, sourceLanguage: String, targetLanguage: String?): EditRequest =
        EditRequest(
            selected = selected,
            operation = operationFor(spoken),
            spokenInstruction = spoken,
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage
        )
}
