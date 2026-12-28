package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceHistoryCodecTest {

    @Test
    fun `roundtrip keeps order and text`() {
        val items = listOf("first transcript", "second one", "third")
        val restored = VoiceHistoryCodec.decode(VoiceHistoryCodec.encode(items))
        assertEquals(items, restored)
    }

    @Test
    fun `newlines inside a transcript do not break the format`() {
        val tricky = "line one\nline two\n\nline four"
        val restored = VoiceHistoryCodec.decode(VoiceHistoryCodec.encode(listOf(tricky, "other")))
        assertEquals(listOf(tricky, "other"), restored)
    }

    @Test
    fun `cyrillic and emoji survive`() {
        val items = listOf("Привет, мир!", "ok 👍🏽 done", "日本語も")
        assertEquals(items, VoiceHistoryCodec.decode(VoiceHistoryCodec.encode(items)))
    }

    @Test
    fun `blank entries are dropped`() {
        val restored = VoiceHistoryCodec.decode(VoiceHistoryCodec.encode(listOf("keep", "", "   ")))
        assertEquals(listOf("keep"), restored)
    }

    @Test
    fun `decode of null or garbage is empty, never throws`() {
        assertTrue(VoiceHistoryCodec.decode(null).isEmpty())
        assertTrue(VoiceHistoryCodec.decode("").isEmpty())
        assertTrue(VoiceHistoryCodec.decode("not base64 !!!").isEmpty())
    }

    @Test
    fun `add puts the newest first and removes duplicates`() {
        val start = listOf("b", "a")
        val next = VoiceHistoryCodec.add(start, "c")
        assertEquals(listOf("c", "b", "a"), next)

        val again = VoiceHistoryCodec.add(next, "b")
        assertEquals(listOf("b", "c", "a"), again)
    }

    @Test
    fun `add never grows past the limit`() {
        var list = emptyList<String>()
        repeat(30) { list = VoiceHistoryCodec.add(list, "entry $it") }
        assertEquals(VoiceHistoryCodec.MAX, list.size)
        assertEquals("entry 29", list.first())
        assertEquals("entry 10", list.last())
    }

    @Test
    fun `add ignores blank text`() {
        assertEquals(listOf("a"), VoiceHistoryCodec.add(listOf("a"), "   "))
    }
}
