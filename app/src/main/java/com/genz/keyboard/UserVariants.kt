package com.genz.keyboard

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

    /**
     * Подпись клавиши в нижнем регистре → символы; первый — главный.
     * Compose-состояние: клавиатура перерисовывается сразу, как только набор поменяли,
     * без закрытия и открытия клавиатуры.
     */
    var map by mutableStateOf<Map<String, List<String>>>(emptyMap())
        private set

    private var raw: String? = null

    /** Почему строку не удалось принять. Сообщение подбирает экран — здесь только код. */
    enum class SpecError { EMPTY, NO_EQUALS, BAD_KEY, NO_SYMBOLS }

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
        val text = o.toString()
        raw = text
        map = m.filterValues { it.isNotEmpty() }
        KeyboardPrefs.edit(context) { putString(PREF, text) }
    }

    /** Чистая часть: новая карта после добавления или замены набора. */
    fun upsertMap(map: Map<String, List<String>>, key: String, symbols: List<String>): Map<String, List<String>> {
        val k = key.trim().lowercase()
        val clean = symbols.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_SYMBOLS)
        if (k.isEmpty() || clean.isEmpty()) return map
        return map + (k to clean)
    }

    /** Чистая часть: новая карта после удаления одного символа. */
    fun removeSymbolMap(map: Map<String, List<String>>, key: String, symbol: String): Map<String, List<String>> {
        val k = key.lowercase()
        val list = map[k] ?: return map
        val next = list.filterNot { it == symbol }
        return if (next.isEmpty()) map - k else map + (k to next)
    }

    /** Чистая часть: новая карта после удаления клавиши. */
    fun removeKeyMap(map: Map<String, List<String>>, key: String): Map<String, List<String>> = map - key.lowercase()

    /** Добавить набор или заменить существующий. */
    fun upsert(context: Context, key: String, symbols: List<String>) =
        save(context, upsertMap(map, key, symbols))

    /** Убрать один символ; если символов не осталось — убрать и клавишу. */
    fun removeSymbol(context: Context, key: String, symbol: String) =
        save(context, removeSymbolMap(map, key, symbol))

    fun removeKey(context: Context, key: String) = save(context, removeKeyMap(map, key))

    /**
     * «$ ₽ €», «$₽€» или «$, ₽, €» → символы. Слитная строка без пробелов режется по одному
     * символу, с учётом эмодзи и составных знаков.
     */
    fun split(text: String): List<String> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        val parts = t.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        if (parts.size > 1) return parts.distinct().take(MAX_SYMBOLS)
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
        return out.distinct().take(MAX_SYMBOLS)
    }

    /** Проверка строки «d = $ ₽ €» до сохранения. null — всё в порядке. */
    fun validate(spec: String): SpecError? {
        val s = spec.trim()
        if (s.isEmpty()) return SpecError.EMPTY
        val i = s.indexOf('=')
        if (i < 0) return SpecError.NO_EQUALS
        val key = s.substring(0, i).trim()
        // одна буква или цифра: один символ и не пробел
        if (key.length != 1 || key.isBlank() || !key[0].isLetterOrDigit()) return SpecError.BAD_KEY
        if (split(s.substring(i + 1)).isEmpty()) return SpecError.NO_SYMBOLS
        return null
    }

    /** Строка из настроек вида «к=кгҝ; d=$₽€» → карта. Пустые и битые пары пропускаются. */
    fun parseSpec(spec: String): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        spec.split(';', '\n').forEach { part ->
            val i = part.indexOf('=')
            if (i <= 0) return@forEach
            val key = part.substring(0, i).trim().lowercase()
            val symbols = split(part.substring(i + 1))
            if (key.length == 1 && key[0].isLetterOrDigit() && symbols.isNotEmpty()) out[key] = symbols
        }
        return out
    }

    fun formatSpec(m: Map<String, List<String>>): String =
        m.entries.joinToString("; ") { (k, v) -> "$k = ${v.joinToString(" ")}" }

    const val MAX_SYMBOLS = 12
}
