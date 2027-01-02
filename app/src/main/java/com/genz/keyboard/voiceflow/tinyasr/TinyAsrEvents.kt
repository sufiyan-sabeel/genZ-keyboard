package com.genz.keyboard.voiceflow.tinyasr

import org.json.JSONArray
import org.json.JSONObject

/**
 * Разбор событий живой сессии TinyASR. Формат описан в tinyasr.h:
 *
 * ```
 * {"type":"commit","words":[{"text":"Hello,","start":0.52,"end":0.9}]}
 * {"type":"partial","open":[...],"tail":[...]}
 * {"type":"replace","words":[...]}
 * {"type":"eou","at":3.1,"p":0.93}
 * ```
 *
 * Чистые функции: ни Android, ни нативной библиотеки — поэтому проверяются тестами.
 */
object TinyAsrEvents {

    data class Word(val text: String, val join: Boolean = false)

    /** Что пришло в одном ответе push/finish. */
    data class Batch(
        val committed: List<Word> = emptyList(),
        val partial: List<Word> = emptyList(),
        val replace: List<Word>? = null,
        val eouProbability: Float? = null
    )

    fun parse(json: String?): Batch {
        if (json.isNullOrBlank()) return Batch()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return Batch()
        var committed = emptyList<Word>()
        var partial = emptyList<Word>()
        var replace: List<Word>? = null
        var eou: Float? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            when (o.optString("type")) {
                "commit" -> committed = committed + words(o.optJSONArray("words"))
                "partial" -> partial = words(o.optJSONArray("open")) + words(o.optJSONArray("tail"))
                "replace" -> replace = words(o.optJSONArray("words"))
                "eou" -> eou = o.optDouble("p", 0.0).toFloat()
            }
        }
        return Batch(committed, partial, replace, eou)
    }

    private fun words(a: JSONArray?): List<Word> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text")
            if (text.isEmpty()) null else Word(text, o.optBoolean("join", false))
        }
    }

    /** Склеить слова: пробел между ними, если слово не просит join. */
    fun join(words: List<Word>): String {
        val sb = StringBuilder()
        for (w in words) {
            if (sb.isNotEmpty() && !w.join) sb.append(' ')
            sb.append(w.text)
        }
        return sb.toString()
    }

    /** Итог сессии: коммиты по порядку; replace (с tinypar) заменяет всё. */
    fun transcript(committed: List<Word>, replace: List<Word>?): String =
        join(replace ?: committed)
}
