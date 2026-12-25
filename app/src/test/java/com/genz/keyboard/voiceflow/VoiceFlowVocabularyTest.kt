package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Словарь: разбор, чистка, инструкция для ИИ и главное правило — ничего не выдумывать. */
class VoiceFlowVocabularyTest {

    @Test
    fun `parse keeps one word per line and drops comments and blanks`() {
        val text = """
            Kubernetes   # container platform
            GenZ

            Sufiyan
            # whole-line comment
        """.trimIndent()
        assertEquals(listOf("Kubernetes", "GenZ", "Sufiyan"), VoiceFlowVocabulary.parse(text))
    }

    @Test
    fun `parse removes duplicates regardless of case`() {
        assertEquals(listOf("GenZ"), VoiceFlowVocabulary.parse("GenZ\ngenz\nGENZ"))
    }

    @Test
    fun `invalid entries are rejected`() {
        assertFalse(VoiceFlowVocabulary.isValid(""))
        assertFalse(VoiceFlowVocabulary.isValid("   "))
        assertFalse(VoiceFlowVocabulary.isValid("!!! ..."))
        assertFalse(VoiceFlowVocabulary.isValid("x".repeat(200)))
        assertTrue(VoiceFlowVocabulary.isValid("Kubernetes"))
        assertTrue(VoiceFlowVocabulary.isValid("Gen Z"))
    }

    @Test
    fun `normalize collapses whitespace`() {
        assertEquals("Gen Z Keyboard", VoiceFlowVocabulary.normalize("  Gen   Z\tKeyboard "))
    }

    @Test
    fun `format round trips through parse`() {
        val words = listOf("Kubernetes", "GenZ", "Sufiyan")
        assertEquals(words, VoiceFlowVocabulary.parse(VoiceFlowVocabulary.format(words)))
    }

    @Test
    fun `instruction is empty for an empty vocabulary`() {
        assertEquals("", VoiceFlowVocabulary.instruction(emptyList()))
        assertEquals("", VoiceFlowVocabulary.instruction(listOf("   ", "!!!")))
    }

    @Test
    fun `instruction forbids inserting a term that was not spoken`() {
        val text = VoiceFlowVocabulary.instruction(listOf("Kubernetes", "GenZ"))
        assertTrue(text.contains("Kubernetes"))
        assertTrue(text.contains("GenZ"))
        assertTrue("must forbid inventing words", text.contains("Do not insert a term that was not spoken"))
    }

    @Test
    fun `instruction caps the list so the prompt stays small`() {
        val many = (1..500).map { "term$it" }
        val text = VoiceFlowVocabulary.instruction(many)
        assertTrue(text.length < 1200)
    }
}
