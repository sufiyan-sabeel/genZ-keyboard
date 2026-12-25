package com.genz.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Свои символы при удержании клавиши — идея из Expressive Keyboard 11.3.4.
 *
 * Для любой буквы можно задать свой набор: «d → $ ₽ €». Первый символ — главный: он подписан
 * мелко на клавише и стоит посередине окна удержания. Свой набор важнее каталога и плагинов,
 * потому что это осознанный выбор пользователя.
 */
object UserVariants {

    const val PREF = "key_variants"

    /** Подпись клавиши в нижнем регистре → символы; первый — главный. */
    @Volatile
    var map: Map<String, List<String>> = emptyMap()
        private set

    private var raw: String? = null

    fun parse(s: String?): Map<String, List<String>> = runCatching {
        if (s.isNullOrBlank()) return emptyMap()
        val o = JSONObject(s)
        buildMap {
            for (k in o.keys()) {
                val a = o.optJSONArray(k) ?: continue
                val list = (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() }
                if (k.isNotEmpty() && list.isNotEmpty()) put(k, list)
            }
        }
    }.getOrDefault(emptyMap())

    /** Вызывается при чтении настроек: строка не поменялась — разбирать заново не нужно. */
    fun update(s: String?) {
        if (s == raw) return
        raw = s
        map = parse(s)
    }

    fun has(label: String): Boolean = map.containsKey(label.lowercase())

    /** Главный символ — подпись на клавише. */
    fun primary(label: String): String? = map[label.lowercase()]?.firstOrNull()

    /** Варианты для окна удержания: главный — посередине, как у цифр верхнего ряда. */
    fun variants(label: String, upper: Boolean): List<String>? {
        val list = map[label.lowercase()] ?: return null
        val primary = list.first()
        val rest = list.drop(1).toMutableList()
        rest.add((rest.size + 1) / 2, primary)
        return if (upper) rest.map { if (it.length == 1 && it[0].isLetter()) it.uppercase() else it } else rest
    }

    fun save(context: Context, m: Map<String, List<String>>) {
        val o = JSONObject()
        for ((k, v) in m) if (v.isNotEmpty()) o.put(k, JSONArray(v))
        KeyboardPrefs.edit(context) { putString(PREF, o.toString()) }
    }

    /**
     * «$ ₽ €», «$₽€» или «$, ₽, €» → символы. Слитная строка без пробелов режется по одному
     * символу, с учётом эмодзи и составных знаков.
     */
    fun split(text: String): List<String> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        val parts = t.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        if (parts.size > 1) return parts.distinct().take(12)
        val out = ArrayList<String>()
        val it = java.text.BreakIterator.getCharacterInstance()
        it.setText(t)
        var start = it.first()
        var end = it.next()
        while (end != java.text.BreakIterator.DONE) {
            out += t.substring(start, end)
            start = end
            end = it.next()
        }
        return out.distinct().take(12)
    }

    /** Строка из настроек вида «к=кгҝ; d=$₽€» → карта. Пустые и битые пары пропускаются. */
    fun parseSpec(spec: String): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        spec.split(';', '\n').forEach { part ->
            val i = part.indexOf('=')
            if (i <= 0) return@forEach
            val key = part.substring(0, i).trim().lowercase()
            val symbols = split(part.substring(i + 1))
            if (key.length == 1 && symbols.isNotEmpty()) out[key] = symbols
        }
        return out
    }

    fun formatSpec(m: Map<String, List<String>>): String =
        m.entries.joinToString("; ") { (k, v) -> "$k=${v.joinToString(" ")}" }
}
