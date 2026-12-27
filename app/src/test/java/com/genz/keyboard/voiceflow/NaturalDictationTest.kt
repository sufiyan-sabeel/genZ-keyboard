package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Естественная диктовка: паразиты, заикания, «отмени», заглавные и точка. */
class NaturalDictationTest {

    private fun en(t: String) = NaturalDictation.apply(t, "en")
    private fun ru(t: String) = NaturalDictation.apply(t, "ru")

    @Test
    fun `the example from the brief comes out clean`() {
        val out = en("Hey um I think we should ah go tomorrow because today is busy.")
        assertEquals("Hey I think we should go tomorrow because today is busy.", out)
    }

    @Test
    fun `russian fillers are removed`() {
        val out = ru("ну привет э-э как дела типа нормально")
        assertEquals("Привет как дела нормально.", out)
    }

    @Test
    fun `a stutter is collapsed`() {
        assertEquals("Я пошёл домой.", ru("я я пошёл домой"))
        assertEquals("I went home.", en("I I went home"))
    }

    @Test
    fun `a repeated phrase is collapsed`() {
        assertEquals("Go to the shop.", en("go to the shop go to the shop"))
    }

    @Test
    fun `capitalisation starts every sentence`() {
        val out = en("hello there. how are you? fine thanks.")
        assertEquals("Hello there. How are you? Fine thanks.", out)
    }

    @Test
    fun `a full stop is added at the end`() {
        assertEquals("Hello world.", en("hello world"))
    }

    @Test
    fun `an existing question mark is not replaced`() {
        assertEquals("How are you?", en("how are you?"))
    }

    @Test
    fun `a number at the end is left alone`() {
        assertEquals("I have 3 apples.", en("i have 3 apples"))
    }

    @Test
    fun `numbers are not collapsed as stutters`() {
        assertEquals("Call 9 9 9.", en("call 9 9 9"))
    }

    @Test
    fun `scratch that removes the previous sentence`() {
        val out = en("book a table for two. scratch that")
        assertEquals("Book a table for two.", out)
    }

    @Test
    fun `scratch that on its own leaves nothing`() {
        assertEquals("", en("scratch that"))
    }

    @Test
    fun `filler removal can be turned off`() {
        val out = NaturalDictation.apply(
            "hey um hello", "en",
            NaturalDictation.Options(fillers = false, autoPunctuation = false)
        )
        assertTrue(out.contains("um"))
    }

    @Test
    fun `punctuation can be turned off`() {
        val out = NaturalDictation.apply(
            "hello there", "en",
            NaturalDictation.Options(autoPunctuation = false)
        )
        assertEquals("hello there", out)
    }

    @Test
    fun `spoken symbols are off by default so ordinary words survive`() {
        assertEquals("The period is long.", en("the period is long"))
    }

    @Test
    fun `spoken symbols work when enabled`() {
        val out = NaturalDictation.apply(
            "hello comma how are you question mark", "en",
            NaturalDictation.Options(spokenSymbols = true)
        )
        assertEquals("Hello, how are you?", out)
    }

    @Test
    fun `a new paragraph word becomes a paragraph break`() {
        val out = NaturalDictation.apply(
            "first part new paragraph second part", "en",
            NaturalDictation.Options(spokenSymbols = true)
        )
        assertTrue(out.contains("\n\n"))
        assertTrue(out.startsWith("First part"))
        assertTrue(out.trimEnd().endsWith("Second part."))
    }

    @Test
    fun `empty input stays empty`() {
        assertEquals("", en(""))
        assertEquals("", en("   "))
    }

    @Test
    fun `non latin languages keep their words`() {
        val out = NaturalDictation.apply("привет как дела", "hi")
        assertEquals("Привет как дела.", out)
    }

    @Test
    fun `ensureEndPunctuation does not double a stop`() {
        assertEquals("Done.", NaturalDictation.ensureEndPunctuation("Done."))
        assertEquals("Done!", NaturalDictation.ensureEndPunctuation("Done!"))
        assertEquals("Done.", NaturalDictation.ensureEndPunctuation("Done"))
    }

    @Test
    fun `exact wording bypasses all of this`() = kotlinx.coroutines.runBlocking {
        // контракт: точная расшифровка идёт мимо NaturalDictation и мимо ИИ
        val raw = "hey um hello"
        val res = VoiceFlowTextEnhancer.enhanceCore(
            raw,
            EnhanceRequest(mode = EnhanceMode.CLEAN, exact = true),
            hasLlm = false,
            aiCall = { _, _ -> Result.failure(IllegalStateException("must not be called")) }
        )
        assertEquals(raw, res.enhanced)
    }

    @Test
    fun `clean mode now applies natural punctuation`() = kotlinx.coroutines.runBlocking {
        val res = VoiceFlowTextEnhancer.enhanceCore(
            "hey um i think so",
            EnhanceRequest(mode = EnhanceMode.CLEAN, sourceLanguage = "en"),
            hasLlm = false,
            aiCall = { _, _ -> Result.failure(IllegalStateException("must not be called")) }
        )
        assertEquals("Hey i think so.", res.enhanced)
    }
}
