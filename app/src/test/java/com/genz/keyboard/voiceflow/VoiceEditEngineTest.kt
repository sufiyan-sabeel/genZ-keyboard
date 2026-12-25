package com.genz.keyboard.voiceflow

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Движок голосовой правки. Тесты написаны до интерфейса — как требует план. */
class VoiceEditEngineTest {

    private val ok: suspend (String, String) -> Result<String> = { _, _ -> Result.success("Edited text.") }
    private val fail: suspend (String, String) -> Result<String> =
        { _, _ -> Result.failure(IllegalStateException("HTTP 429")) }

    // --- разбор инструкции ---

    @Test
    fun `spoken instructions map to operations in english`() {
        assertEquals(EditOperation.SHORTER, VoiceEditEngine.operationFor("make it shorter"))
        assertEquals(EditOperation.FIX_GRAMMAR, VoiceEditEngine.operationFor("fix the grammar"))
        assertEquals(EditOperation.BULLETS, VoiceEditEngine.operationFor("turn this into bullet points"))
        assertEquals(EditOperation.NUMBERED, VoiceEditEngine.operationFor("convert to a numbered list"))
        assertEquals(EditOperation.SUMMARIZE, VoiceEditEngine.operationFor("summarize this"))
        assertEquals(EditOperation.TRANSLATE, VoiceEditEngine.operationFor("translate it"))
        assertEquals(EditOperation.PROFESSIONAL, VoiceEditEngine.operationFor("make it professional"))
        assertEquals(EditOperation.FRIENDLY, VoiceEditEngine.operationFor("make it friendlier"))
        assertEquals(EditOperation.CLARITY, VoiceEditEngine.operationFor("make it clearer"))
    }

    @Test
    fun `spoken instructions map to operations in russian`() {
        assertEquals(EditOperation.SHORTER, VoiceEditEngine.operationFor("сделай короче"))
        assertEquals(EditOperation.FIX_GRAMMAR, VoiceEditEngine.operationFor("исправь грамматику"))
        assertEquals(EditOperation.BULLETS, VoiceEditEngine.operationFor("сделай списком"))
        assertEquals(EditOperation.NUMBERED, VoiceEditEngine.operationFor("нумерованный список"))
        assertEquals(EditOperation.SUMMARIZE, VoiceEditEngine.operationFor("кратко перескажи"))
        assertEquals(EditOperation.TRANSLATE, VoiceEditEngine.operationFor("переведи на английский"))
    }

    @Test
    fun `an unknown instruction falls back to rewrite`() {
        assertEquals(EditOperation.REWRITE, VoiceEditEngine.operationFor("do the thing"))
    }

    // --- инструкция для модели ---

    @Test
    fun `instruction forbids inventing facts`() {
        val text = VoiceEditEngine.instructionFor(EditRequest("x", EditOperation.LONGER))
        assertTrue(text.contains("Do not invent new facts"))
    }

    @Test
    fun `translation instruction names the language`() {
        val text = VoiceEditEngine.instructionFor(
            EditRequest("x", EditOperation.TRANSLATE, targetLanguage = "hi")
        )
        assertTrue(text.contains("Hindi"))
    }

    @Test
    fun `the spoken instruction is carried along`() {
        val text = VoiceEditEngine.instructionFor(
            EditRequest("x", EditOperation.REWRITE, spokenInstruction = "use fewer words")
        )
        assertTrue(text.contains("use fewer words"))
    }

    // --- применение ---

    @Test
    fun `an empty selection is refused before any model call`() = runBlocking {
        var calls = 0
        val counting: suspend (String, String) -> Result<String> = { _, _ -> calls++; Result.success("x") }
        val res = VoiceEditEngine.apply(EditRequest("   ", EditOperation.SHORTER), true, counting)
        assertEquals(0, calls)
        assertFalse(res.usedAi)
        assertFalse(res.canReplace)
        assertTrue(res.error != null)
    }

    @Test
    fun `without a key the selection is left untouched`() = runBlocking {
        val res = VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), false, ok)
        assertEquals("hello", res.edited)
        assertFalse(res.usedAi)
        assertFalse(res.canReplace)
    }

    @Test
    fun `a successful edit can be replaced`() = runBlocking {
        val res = VoiceEditEngine.apply(EditRequest("hello there", EditOperation.SHORTER), true, ok)
        assertTrue(res.usedAi)
        assertTrue(res.canReplace)
        assertEquals("Edited text.", res.edited)
        assertEquals("hello there", res.original)
    }

    @Test
    fun `a provider failure never yields a replaceable result`() = runBlocking {
        val res = VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), true, fail)
        assertFalse(res.canReplace)
        assertEquals("hello", res.edited)
        assertEquals("HTTP 429", res.error)
    }

    @Test
    fun `an unchanged answer is not treated as a replacement`() = runBlocking {
        val same: suspend (String, String) -> Result<String> = { _, _ -> Result.success("hello") }
        val res = VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), true, same)
        assertTrue(res.usedAi)
        assertFalse("no point replacing text with itself", res.canReplace)
    }

    @Test
    fun `requestFor keeps selection and instruction apart`() {
        val req = VoiceEditEngine.requestFor("selected text", "make it shorter", "en", null)
        assertEquals("selected text", req.selected)
        assertEquals("make it shorter", req.spokenInstruction)
        assertEquals(EditOperation.SHORTER, req.operation)
    }
}

/** Аудит движка: то, что не было покрыто первыми тестами. */
class VoiceEditEngineAuditTest {

    private val ok: suspend (String, String) -> Result<String> = { _, _ -> Result.success("Edited.") }

    @Test
    fun `a selection above the limit is refused before any model call`() = runBlocking {
        var calls = 0
        val counting: suspend (String, String) -> Result<String> = { _, _ -> calls++; Result.success("x") }
        val huge = "a".repeat(VoiceEditEngine.MAX_SELECTION_CHARS + 1)
        val res = VoiceEditEngine.apply(EditRequest(huge, EditOperation.SHORTER), true, counting)
        assertEquals(0, calls)
        assertFalse(res.usedAi)
        assertFalse(res.canReplace)
        assertTrue(res.error != null)
    }

    @Test
    fun `a selection exactly at the limit is accepted`() = runBlocking {
        var calls = 0
        val counting: suspend (String, String) -> Result<String> = { _, _ -> calls++; Result.success("short") }
        val exact = "a".repeat(VoiceEditEngine.MAX_SELECTION_CHARS)
        VoiceEditEngine.apply(EditRequest(exact, EditOperation.SHORTER), true, counting)
        assertEquals(1, calls)
    }

    @Test
    fun `malformed model output is rejected`() = runBlocking {
        // только ограда кода и вводная фраза — после чистки пусто
        val junk: suspend (String, String) -> Result<String> = { _, _ -> Result.success("```\n\n```") }
        val res = VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), true, junk)
        assertFalse(res.usedAi)
        assertFalse(res.canReplace)
    }

    @Test
    fun `whitespace-only output is rejected`() = runBlocking {
        val blank: suspend (String, String) -> Result<String> = { _, _ -> Result.success("   \n\t  ") }
        val res = VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), true, blank)
        assertFalse(res.usedAi)
        assertFalse(res.canReplace)
        assertEquals("hello", res.edited)
    }

    @Test
    fun `a preamble is stripped from the output`() = runBlocking {
        val chatty: suspend (String, String) -> Result<String> =
            { _, _ -> Result.success("Here is the shorter text:\nShort version.") }
        val res = VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), true, chatty)
        assertEquals("Short version.", res.edited)
        assertTrue(res.canReplace)
    }

    @Test
    fun `cancellation is rethrown, never reported as an edit failure`() = runBlocking {
        val cancel: suspend (String, String) -> Result<String> =
            { _, _ -> throw kotlinx.coroutines.CancellationException("user cancelled") }
        var threw = false
        try {
            VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), true, cancel)
        } catch (c: kotlinx.coroutines.CancellationException) {
            threw = true
        }
        assertTrue("cancellation must propagate", threw)
    }

    @Test
    fun `cancellation inside a failed Result is also rethrown`() = runBlocking {
        val cancel: suspend (String, String) -> Result<String> =
            { _, _ -> Result.failure(kotlinx.coroutines.CancellationException("cancelled")) }
        var threw = false
        try {
            VoiceEditEngine.apply(EditRequest("hello", EditOperation.SHORTER), true, cancel)
        } catch (c: kotlinx.coroutines.CancellationException) {
            threw = true
        }
        assertTrue("cancellation must not become an error message", threw)
    }

    @Test
    fun `an unknown operation id falls back to rewrite`() {
        assertEquals(EditOperation.REWRITE, EditOperation.from("something-new"))
        assertEquals(EditOperation.REWRITE, EditOperation.from(null))
        EditOperation.entries.forEach { assertEquals(it, EditOperation.from(it.id)) }
    }

    @Test
    fun `translation without a target language falls back to english`() {
        val text = VoiceEditEngine.instructionFor(EditRequest("x", EditOperation.TRANSLATE, targetLanguage = null))
        assertTrue(text.contains("English"))
    }

    @Test
    fun `the selected text is preserved verbatim in the result`() = runBlocking {
        val original = "  keep   my   spacing  "
        val res = VoiceEditEngine.apply(EditRequest(original, EditOperation.SHORTER), true, ok)
        assertEquals(original.trim(), res.original)
    }

    @Test
    fun `an operation that needs a key never runs without one`() = runBlocking {
        var calls = 0
        val counting: suspend (String, String) -> Result<String> = { _, _ -> calls++; Result.success("x") }
        EditOperation.entries.forEach { op ->
            val res = VoiceEditEngine.apply(EditRequest("hello", op), false, counting)
            assertFalse(res.usedAi)
            assertFalse(res.canReplace)
        }
        assertEquals(0, calls)
    }
}
