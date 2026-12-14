package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Маршрутизация улучшения текста. Провайдер подменяется лямбдой, поэтому сети здесь нет.
 */
class VoiceFlowTextEnhancerTest {

    private fun request(
        mode: EnhanceMode = EnhanceMode.GRAMMAR,
        tone: WritingTone = WritingTone.NEUTRAL,
        source: String = "en",
        target: String? = null
    ) = EnhanceRequest(mode, tone, source, target)

    @Test
    fun `instruction is empty for original and clean`() {
        assertEquals("", VoiceFlowTextEnhancer.instructionFor(request(mode = EnhanceMode.ORIGINAL)))
        assertEquals("", VoiceFlowTextEnhancer.instructionFor(request(mode = EnhanceMode.CLEAN)))
    }

    @Test
    fun `grammar instruction forbids adding information`() {
        val text = VoiceFlowTextEnhancer.instructionFor(request(mode = EnhanceMode.GRAMMAR))
        assertTrue(text.contains("Correct spelling"))
        assertTrue(text.contains("Do not add or remove information"))
    }

    @Test
    fun `tone is appended only when it is not neutral`() {
        val neutral = VoiceFlowTextEnhancer.instructionFor(request(mode = EnhanceMode.NATURAL))
        val formal = VoiceFlowTextEnhancer.instructionFor(request(mode = EnhanceMode.NATURAL, tone = WritingTone.FORMAL))
        assertFalse(neutral.contains("formal"))
        assertTrue(formal.contains("formal, respectful"))
    }

    @Test
    fun `translation instruction names the target language`() {
        val text = VoiceFlowTextEnhancer.translationInstruction("Hindi")
        assertTrue(text.contains("Hindi"))
        assertTrue(text.contains("only the translation"))
    }

    @Test
    fun `sanitize strips code fences and quotes`() {
        assertEquals("Hello there.", VoiceFlowTextEnhancer.sanitize("```\nHello there.\n```"))
        assertEquals("Hello there.", VoiceFlowTextEnhancer.sanitize("\"Hello there.\""))
        assertEquals("Hello there.", VoiceFlowTextEnhancer.sanitize("«Hello there.»"))
    }

    @Test
    fun `sanitize strips a preamble line`() {
        assertEquals(
            "Hello there.",
            VoiceFlowTextEnhancer.sanitize("Here is the corrected text:\nHello there.")
        )
        assertEquals(
            "नमस्ते।",
            VoiceFlowTextEnhancer.sanitize("Here is the translation:\nनमस्ते।")
        )
    }

    @Test
    fun `sanitize keeps a sentence that merely ends with a colon`() {
        val input = "He said the following: it was fine."
        assertEquals(input, VoiceFlowTextEnhancer.sanitize(input))
    }

    @Test
    fun `ai is not needed for original, clean or same-language text`() {
        assertFalse(VoiceFlowTextEnhancer.needsAi(request(mode = EnhanceMode.ORIGINAL)))
        assertFalse(VoiceFlowTextEnhancer.needsAi(request(mode = EnhanceMode.CLEAN)))
        assertTrue(VoiceFlowTextEnhancer.needsAi(request(mode = EnhanceMode.GRAMMAR)))
        assertTrue(VoiceFlowTextEnhancer.needsAi(request(mode = EnhanceMode.CLEAN, target = "hi")))
        assertFalse(VoiceFlowTextEnhancer.needsAi(request(mode = EnhanceMode.CLEAN, source = "en", target = "en")))
    }

    @Test
    fun `language name is human readable`() {
        assertEquals("Hindi", VoiceFlowTextEnhancer.languageName("hi"))
        assertEquals("Hindi", VoiceFlowTextEnhancer.languageName("hi-IN"))
        assertEquals("Kannada", VoiceFlowTextEnhancer.languageName("kn"))
        assertEquals("English", VoiceFlowTextEnhancer.languageName("en-GB"))
        assertEquals("xx", VoiceFlowTextEnhancer.languageName("xx"))
    }

    @Test
    fun `tone ids round trip`() {
        WritingTone.entries.forEach { assertEquals(it, WritingTone.from(it.id)) }
        EnhanceMode.entries.forEach { assertEquals(it, EnhanceMode.from(it.id)) }
        assertEquals(EnhanceMode.CLEAN, EnhanceMode.from("nonsense"))
        assertEquals(WritingTone.NEUTRAL, WritingTone.from(null))
    }

    private val ok: suspend (String, String) -> Result<String> = { _, _ -> Result.success("Enhanced.") }
    private val boom: suspend (String, String) -> Result<String> =
        { _, _ -> Result.failure(IllegalStateException("HTTP 429")) }

    @Test
    fun `original mode never calls the model`() = kotlinx.coroutines.runBlocking {
        var calls = 0
        val counting: suspend (String, String) -> Result<String> = { _, _ -> calls++; Result.success("x") }
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hello  world", EnhanceRequest(mode = EnhanceMode.ORIGINAL), hasLlm = true, aiCall = counting
        )
        assertEquals(0, calls)
        assertEquals("hello  world", out.enhanced)
        assertEquals("hello  world", out.original)
        assertFalse(out.usedAi)
    }

    @Test
    fun `clean mode fixes text locally without ai`() = kotlinx.coroutines.runBlocking {
        var calls = 0
        val counting: suspend (String, String) -> Result<String> = { _, _ -> calls++; Result.success("x") }
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hello  world", EnhanceRequest(mode = EnhanceMode.CLEAN), hasLlm = true, aiCall = counting
        )
        assertEquals(0, calls)
        assertEquals("hello world", out.enhanced)
        assertEquals("hello  world", out.original)
    }

    @Test
    fun `without a key the text is still cleaned and the reason is shown`() = kotlinx.coroutines.runBlocking {
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hello  world", EnhanceRequest(mode = EnhanceMode.GRAMMAR), hasLlm = false, aiCall = ok
        )
        assertEquals("hello world", out.enhanced)
        assertFalse(out.usedAi)
        assertTrue(out.note != null)
    }

    @Test
    fun `ai output becomes the enhanced text but the original is kept`() = kotlinx.coroutines.runBlocking {
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hello  world", EnhanceRequest(mode = EnhanceMode.GRAMMAR), hasLlm = true, aiCall = ok
        )
        assertEquals("Enhanced.", out.enhanced)
        assertEquals("hello  world", out.original)
        assertTrue(out.usedAi)
        assertNull(out.error)
    }

    @Test
    fun `a failing provider falls back to the local clean and reports the real error`() =
        kotlinx.coroutines.runBlocking {
            val out = VoiceFlowTextEnhancer.enhanceCore(
                "hello  world", EnhanceRequest(mode = EnhanceMode.GRAMMAR), hasLlm = true, aiCall = boom
            )
            assertEquals("hello world", out.enhanced)
            assertFalse(out.usedAi)
            assertEquals("HTTP 429", out.error)
            assertEquals("hello  world", out.original)
        }

    @Test
    fun `translation is a second call and is kept separate`() = kotlinx.coroutines.runBlocking {
        val calls = mutableListOf<String>()
        val fake: suspend (String, String) -> Result<String> = { instruction, _ ->
            calls += instruction
            if (instruction.contains("Translate")) Result.success("नमस्ते।") else Result.success("Hello there.")
        }
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hello there", EnhanceRequest(mode = EnhanceMode.GRAMMAR, targetLanguage = "hi"), hasLlm = true, aiCall = fake
        )
        assertEquals(2, calls.size)
        assertEquals("Hello there.", out.enhanced)
        assertEquals("नमस्ते।", out.translated)
        assertEquals("hello there", out.original)
    }

    @Test
    fun `a failed translation leaves the text intact and says so`() = kotlinx.coroutines.runBlocking {
        val fake: suspend (String, String) -> Result<String> = { instruction, _ ->
            if (instruction.contains("Translate")) Result.failure(IllegalStateException("quota"))
            else Result.success("Hello there.")
        }
        val out = VoiceFlowTextEnhancer.enhanceCore(
            "hello there", EnhanceRequest(mode = EnhanceMode.GRAMMAR, targetLanguage = "hi"), hasLlm = true, aiCall = fake
        )
        assertEquals("Hello there.", out.enhanced)
        assertNull(out.translated)
        assertEquals("quota", out.error)
    }
}
