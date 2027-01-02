package com.genz.keyboard.voiceflow.tinyasr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Разбор событий сессии TinyASR — формат из tinyasr.h. */
class TinyAsrEventsTest {

    @Test
    fun `commit events append final words`() {
        val json = """[{"type":"commit","words":[{"text":"Hello,","start":0.52,"end":0.9}]}]"""
        val b = TinyAsrEvents.parse(json)
        assertEquals(listOf("Hello,"), b.committed.map { it.text })
    }

    @Test
    fun `partial carries open and tail`() {
        val json = """[{"type":"partial","open":[{"text":"how"}],"tail":[{"text":"are"}]}]"""
        val b = TinyAsrEvents.parse(json)
        assertEquals(listOf("how", "are"), b.partial.map { it.text })
        assertTrue(b.committed.isEmpty())
    }

    @Test
    fun `eou probability is read`() {
        val b = TinyAsrEvents.parse("""[{"type":"eou","at":3.1,"p":0.93}]""")
        assertEquals(0.93f, b.eouProbability ?: 0f, 0.001f)
    }

    @Test
    fun `replace replaces all committed words`() {
        val b = TinyAsrEvents.parse("""[{"type":"replace","words":[{"text":"Hello."},{"text":"World."}]}]""")
        assertEquals(listOf("Hello.", "World."), b.replace?.map { it.text })
        assertEquals("Hello. World.", TinyAsrEvents.transcript(emptyList(), b.replace))
    }

    @Test
    fun `words are joined with spaces unless join is set`() {
        val words = listOf(
            TinyAsrEvents.Word("Hello,"),
            TinyAsrEvents.Word("world"),
            TinyAsrEvents.Word("\n", join = true)
        )
        assertEquals("Hello, world\n", TinyAsrEvents.join(words))
    }

    @Test
    fun `transcript uses commits when there is no replace`() {
        val words = listOf(TinyAsrEvents.Word("Go"), TinyAsrEvents.Word("home"))
        assertEquals("Go home", TinyAsrEvents.transcript(words, null))
    }

    @Test
    fun `several events in one batch are all read`() {
        val json = """[
            {"type":"commit","words":[{"text":"one"}]},
            {"type":"partial","open":[{"text":"two"}]},
            {"type":"eou","at":1.0,"p":0.4}
        ]"""
        val b = TinyAsrEvents.parse(json)
        assertEquals(listOf("one"), b.committed.map { it.text })
        assertEquals(listOf("two"), b.partial.map { it.text })
        assertEquals(0.4f, b.eouProbability ?: 0f, 0.001f)
    }

    @Test
    fun `empty or broken json is an empty batch, not a crash`() {
        assertTrue(TinyAsrEvents.parse(null).committed.isEmpty())
        assertTrue(TinyAsrEvents.parse("").committed.isEmpty())
        assertTrue(TinyAsrEvents.parse("not json").committed.isEmpty())
        assertNull(TinyAsrEvents.parse("[]").eouProbability)
    }
}
