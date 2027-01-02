package com.genz.keyboard.voiceflow.tinyasr

import org.json.JSONArray
import org.json.JSONObject

/**
 * Каталог моделей TinyASR — по правилу из INTEGRATION.md апстрима.
 *
 * Файл `models.json` лежит на HuggingFace и перечисляет пары «языки → файл». Правило версий
 * важнее всего остального: для каждого кода берётся запись с **наибольшей версией, которая
 * не больше `tinyasr_version()` библиотеки**. Более новые записи игнорируются полностью —
 * их нельзя показывать, скачивать или загружать.
 */
object TinyAsrModels {

    data class Entry(val languages: List<String>, val model: String, val version: Int)

    /** Служебные файлы: не языки, а помощники. */
    val HELPERS = setOf("tinylid", "tinypar", "silero-vad")

    private fun norm(code: String): String = code.lowercase().replace('_', '-')

    fun parse(json: String): List<Entry> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val langs = o.optJSONArray("languages") ?: return@mapNotNull null
            val model = o.optString("model")
            val version = o.optInt("version", -1)
            if (model.isBlank() || version < 0) return@mapNotNull null
            val list = (0 until langs.length()).map { langs.optString(it) }.filter { it.isNotBlank() }
            if (list.isEmpty()) null else Entry(list, model, version)
        }
    }

    /**
     * Для каждого кода — лучшая запись: наибольшая версия ≤ [libVersion].
     * При равных версиях побеждает первая по порядку в файле.
     */
    fun resolve(entries: List<Entry>, libVersion: Int): Map<String, Entry> {
        val best = LinkedHashMap<String, Entry>()
        for (e in entries) {
            if (e.version > libVersion) continue
            for (code in e.languages) {
                val key = norm(code)
                val cur = best[key]
                if (cur == null || e.version > cur.version) best[key] = e
            }
        }
        return best
    }

    /** Языковые модели без служебных файлов. */
    fun speechModels(entries: List<Entry>, libVersion: Int): Map<String, Entry> =
        resolve(entries, libVersion).filterKeys { it !in HELPERS }

    /** Базовый язык: `uz-Latn` и `uz-Cyrl` — одна строка «Uzbek». */
    fun baseLanguage(code: String): String = norm(code).substringBefore('-')

    /** Одна запись на базовый язык; вариант по умолчанию — первый код в файле. */
    fun languageRows(entries: List<Entry>, libVersion: Int): List<Pair<String, List<String>>> {
        val byBase = LinkedHashMap<String, MutableList<String>>()
        for ((code, _) in speechModels(entries, libVersion)) {
            byBase.getOrPut(baseLanguage(code)) { ArrayList() }.add(code)
        }
        return byBase.map { (base, codes) -> base to codes.toList() }
    }

    /** Файл, который нужно скачать для языка, или null, если язык не поддерживается. */
    fun modelFor(entries: List<Entry>, libVersion: Int, code: String): Entry? =
        resolve(entries, libVersion)[norm(code)]
}
