package com.genz.keyboard.voiceflow.tinyasr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Правило версий из INTEGRATION.md — то место, где легко показать пользователю чужой файл. */
class TinyAsrModelsTest {

    private val json = """
        [
          {"languages":["tinylid"],"model":"https://x/tinylid.bin.gz","version":10},
          {"languages":["silero-vad"],"model":"https://x/silero_vad.onnx.gz","version":10},
          {"languages":["en","ru","uk"],"model":"https://x/en-ru-uk.tzf.gz","version":10},
          {"languages":["uk"],"model":"https://x/uk.tzf.gz","version":11},
          {"languages":["hi","hi-Deva","mr","mr-Deva","ur"],"model":"https://x/hi-mr-ur.tzf.gz","version":10}
        ]
    """.trimIndent()

    @Test
    fun `parses the catalogue`() {
        val e = TinyAsrModels.parse(json)
        assertEquals(5, e.size)
        assertEquals(listOf("en", "ru", "uk"), e[2].languages)
        assertEquals(10, e[2].version)
    }

    @Test
    fun `a newer entry than the library is ignored completely`() {
        val e = TinyAsrModels.parse(json)
        val r = TinyAsrModels.resolve(e, libVersion = 10)
        assertEquals("https://x/en-ru-uk.tzf.gz", r["uk"]?.model)
        assertEquals(10, r["uk"]?.version)
    }

    @Test
    fun `a newer library takes the newer entry`() {
        val e = TinyAsrModels.parse(json)
        assertEquals("https://x/uk.tzf.gz", TinyAsrModels.resolve(e, libVersion = 11)["uk"]?.model)
        assertEquals("https://x/en-ru-uk.tzf.gz", TinyAsrModels.resolve(e, libVersion = 11)["en"]?.model)
    }

    @Test
    fun `helpers are not offered as languages`() {
        val rows = TinyAsrModels.languageRows(TinyAsrModels.parse(json), 10)
        assertTrue(rows.none { it.first == "tinylid" || it.first == "silero-vad" })
    }

    @Test
    fun `hindi and english are available at version 10`() {
        val e = TinyAsrModels.parse(json)
        assertEquals("https://x/hi-mr-ur.tzf.gz", TinyAsrModels.modelFor(e, 10, "hi")?.model)
        assertEquals("https://x/en-ru-uk.tzf.gz", TinyAsrModels.modelFor(e, 10, "en")?.model)
        assertNull(TinyAsrModels.modelFor(e, 10, "xx"))
    }

    @Test
    fun `codes are matched ignoring case and underscores`() {
        val e = listOf(TinyAsrModels.Entry(listOf("sr_Latn"), "u", 1))
        assertEquals("u", TinyAsrModels.resolve(e, 1)["sr-latn"]?.model)
    }

    @Test
    fun `a base language groups its variants`() {
        assertEquals("uz", TinyAsrModels.baseLanguage("uz-Cyrl"))
        val e = listOf(
            TinyAsrModels.Entry(listOf("uz-Latn"), "a", 1),
            TinyAsrModels.Entry(listOf("uz-Cyrl"), "b", 1)
        )
        val rows = TinyAsrModels.languageRows(e, 1)
        assertEquals(1, rows.size)
        assertEquals(listOf("uz-latn", "uz-cyrl"), rows[0].second)
    }

    @Test
    fun `same version keeps the first entry`() {
        val e = listOf(
            TinyAsrModels.Entry(listOf("en"), "first", 5),
            TinyAsrModels.Entry(listOf("en"), "second", 5)
        )
        assertEquals("first", TinyAsrModels.resolve(e, 5)["en"]?.model)
    }

    @Test
    fun `broken json is an empty catalogue, not a crash`() {
        assertTrue(TinyAsrModels.parse("not json").isEmpty())
        assertTrue(TinyAsrModels.parse("").isEmpty())
    }
}
