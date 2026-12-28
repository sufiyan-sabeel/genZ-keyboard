package com.genz.keyboard.voiceflow

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.genz.keyboard.AiFix
import com.genz.keyboard.AiKeys
import com.genz.keyboard.AiTask
import com.genz.keyboard.tr

/**
 * Голосовая правка выделенного текста — тот самый VoiceEditEngine, но с настоящим экраном.
 *
 * Выделение читается из поля при открытии экрана, замена идёт только после нажатия «Заменить»
 * и только если выделение всё ещё на месте. Никакой автоматической перезаписи.
 */
class VoiceEditSession(private val context: Context, private val keys: () -> AiKeys) {

    /** Что было выделено в поле. Пусто — править нечего. */
    var selection by mutableStateOf("")
        private set

    var operation by mutableStateOf<EditOperation?>(null)
        private set

    var result by mutableStateOf<EditResult?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** Открыть экран правки: запомнить текущее выделение. */
    fun open() {
        selection = VoiceFlowHost.selection()
        operation = null
        result = null
        error = null
    }

    fun close() {
        selection = ""
        operation = null
        result = null
        error = null
    }

    /** Запустить операцию. ИИ вызывается только здесь, по нажатию пользователя. */
    suspend fun run(op: EditOperation, langTag: String = "en") {
        if (busy) return
        busy = true
        error = null
        result = null
        operation = op
        val request = EditRequest(
            selected = selection,
            operation = op,
            sourceLanguage = langTag.substringBefore('-').lowercase()
        )
        val k = keys()
        val out = VoiceEditEngine.apply(
            request,
            hasLlm = AiFix.hasLlm(k),
            aiCall = { instruction, text ->
                AiFix.run(context, text, k, request.sourceLanguage, AiTask.CUSTOM, instruction)
                    .map { it.first }
            }
        )
        result = out
        if (out.error != null) error = out.error
        busy = false
        VoiceFlowDiagnostics.log(
            "edit: done",
            "op=${op.id} ai=${out.usedAi} changed=${out.changed} chars=${out.edited.length}"
        )
    }

    /** Заменить выделение. true — текст в поле изменён. */
    fun replace(): Boolean {
        val out = result ?: return false
        if (!out.canReplace) return false
        val ok = VoiceFlowHost.replaceSelection(out.edited)
        if (ok) {
            selection = ""
            result = null
            operation = null
        } else {
            error = tr("Выделение изменилось — выделите текст заново")
        }
        return ok
    }
}
