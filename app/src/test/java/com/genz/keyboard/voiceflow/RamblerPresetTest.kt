package com.genz.keyboard.voiceflow

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Режим Rambler: пресет поверх существующих настроек, а не новый движок. */
class RamblerPresetTest {

    private fun cfg(
        rambler: Boolean = false,
        exact: Boolean = false,
        natural: Boolean = true,
        spoken: Boolean = false
    ) = VoiceFlowConfig(
        ramblerMode = rambler,
        exactWording = exact,
        naturalPunctuation = natural,
        spokenPunctuation = spoken
    )

    @Test
    fun `rambler on forces natural punctuation and turns exact wording off`() {
        val e = RamblerPreset.resolve(cfg(rambler = true, exact = true, natural = false))
        assertFalse(e.exact)
        assertTrue(e.naturalPunctuation)
    }

    @Test
    fun `rambler off keeps the manual settings`() {
        val e = RamblerPreset.resolve(cfg(rambler = false, exact = true, natural = false))
        assertTrue(e.exact)
        assertFalse(e.naturalPunctuation)
    }

    @Test
    fun `spoken punctuation follows its own switch in both modes`() {
        assertTrue(RamblerPreset.resolve(cfg(rambler = true, spoken = true)).spokenPunctuation)
        assertFalse(RamblerPreset.resolve(cfg(rambler = true, spoken = false)).spokenPunctuation)
        assertTrue(RamblerPreset.resolve(cfg(rambler = false, spoken = true)).spokenPunctuation)
    }

    @Test
    fun `turning rambler off restores what the user had before`() {
        val manual = cfg(rambler = false, exact = true, natural = false)
        val on = manual.copy(ramblerMode = true)
        assertEquals(manual, on.copy(ramblerMode = false))
        assertTrue(RamblerPreset.resolve(manual).exact)
    }

    @Test
    fun `rambler mode makes the enhancer clean the text`() = runBlocking {
        val preset = RamblerPreset.resolve(cfg(rambler = true, exact = true, natural = false))
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hey um go tomorrow. no, actually, go on monday",
            EnhanceRequest(
                mode = EnhanceMode.CLEAN,
                sourceLanguage = "en",
                exact = preset.exact,
                naturalPunctuation = preset.naturalPunctuation,
                spokenPunctuation = preset.spokenPunctuation
            ),
            hasLlm = false,
            aiCall = { _, _ -> Result.failure(IllegalStateException("must not be called")) }
        )
        assertEquals("Go on monday.", out.enhanced)
    }

    @Test
    fun `spoken punctuation reaches the enhancer when enabled`() = runBlocking {
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hello comma how are you question mark",
            EnhanceRequest(
                mode = EnhanceMode.CLEAN,
                sourceLanguage = "en",
                naturalPunctuation = true,
                spokenPunctuation = true
            ),
            hasLlm = false,
            aiCall = { _, _ -> Result.failure(IllegalStateException("must not be called")) }
        )
        assertEquals("Hello, how are you?", out.enhanced)
    }

    @Test
    fun `spoken punctuation stays off when the switch is off`() = runBlocking {
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "the period is long",
            EnhanceRequest(mode = EnhanceMode.CLEAN, sourceLanguage = "en", spokenPunctuation = false),
            hasLlm = false,
            aiCall = { _, _ -> Result.failure(IllegalStateException("must not be called")) }
        )
        assertEquals("The period is long.", out.enhanced)
    }

    @Test
    fun `the config defaults are off so nothing changes for existing users`() {
        val c = VoiceFlowConfig()
        assertFalse(c.ramblerMode)
        assertFalse(c.spokenPunctuation)
    }
}
