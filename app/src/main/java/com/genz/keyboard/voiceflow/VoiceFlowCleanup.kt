package com.genz.keyboard.voiceflow

import android.content.Context
import com.genz.keyboard.AiFix
import com.genz.keyboard.AiKeys
import com.genz.keyboard.AiTask
import com.genz.keyboard.LocalSpeechClean
import com.genz.keyboard.tr

/**
 * Чистка расшифровки. Ничего не выдумывает: при сбое ИИ остаётся исходный текст,
 * а пользователю честно показывается, что именно произошло.
 */
object VoiceFlowCleanup {

    data class Result(val cleaned: String, val usedAi: Boolean, val note: String? = null)

    /** Запускает новый улучшатель и переводит его результат в прежний вид для вызывающего кода. */
    suspend fun enhance(
        context: Context,
        raw: String,
        request: EnhanceRequest,
        keys: AiKeys
    ): EnhanceResult = VoiceFlowTextEnhancer.enhance(context, raw, request, keys)

    suspend fun clean(
        context: Context,
        raw: String,
        languageTag: String,
        mode: CleanupMode,
        keys: AiKeys
    ): Result {
        val text = raw.trim()
        if (text.isEmpty() || mode == CleanupMode.OFF) return Result(text, usedAi = false)
        val langId = languageTag.substringBefore('-').lowercase()

        if (mode == CleanupMode.AI) {
            if (!AiFix.hasLlm(keys)) {
                return Result(LocalSpeechClean.clean(text, langId).ifBlank { text }, usedAi = false,
                    note = tr("Ключ ИИ не задан — почистил без ИИ"))
            }
            val ai = runCatching { AiFix.run(context, text, keys, langId, AiTask.DICTATION) }.getOrNull()
            val cleaned = ai?.getOrNull()?.first?.trim()
            if (!cleaned.isNullOrBlank()) return Result(cleaned, usedAi = true)
            return Result(
                LocalSpeechClean.clean(text, langId).ifBlank { text },
                usedAi = false,
                note = tr("ИИ не ответил — почистил без ИИ")
            )
        }

        return Result(LocalSpeechClean.clean(text, langId).ifBlank { text }, usedAi = false)
    }
}
