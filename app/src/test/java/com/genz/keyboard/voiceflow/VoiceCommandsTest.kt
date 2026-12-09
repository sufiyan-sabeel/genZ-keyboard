package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCommandsTest {

    @Test
    fun `whole utterance is a command`() {
        val r = VoiceCommands.detect("новая строка", enabled = true)
        assertEquals("", r.text)
        assertEquals(VoiceCommands.Action.NEW_LINE, r.action)
    }

    @Test
    fun `trailing command after comma is split off`() {
        val r = VoiceCommands.detect("встретимся в пять, вопросительный знак", enabled = true)
        assertEquals("встретимся в пять", r.text)
        assertEquals(VoiceCommands.Action.QUESTION, r.action)
    }

    @Test
    fun `command word inside a sentence is not a command`() {
        val r = VoiceCommands.detect("поставь точку в конце письма", enabled = true)
        assertNull(r.action)
        assertEquals("поставь точку в конце письма", r.text)
    }

    @Test
    fun `english commands work too`() {
        val r = VoiceCommands.detect("send it tomorrow, new line", enabled = true)
        assertEquals("send it tomorrow", r.text)
        assertEquals(VoiceCommands.Action.NEW_LINE, r.action)
    }

    @Test
    fun `disabled commands leave text untouched`() {
        val r = VoiceCommands.detect("новая строка", enabled = false)
        assertEquals("новая строка", r.text)
        assertNull(r.action)
    }

    @Test
    fun `empty text is not a command`() {
        val r = VoiceCommands.detect("   ", enabled = true)
        assertNull(r.action)
    }

    @Test
    fun `punctuation added by recogniser does not break matching`() {
        val r = VoiceCommands.detect("готово, точка.", enabled = true)
        assertEquals("готово", r.text)
        assertEquals(VoiceCommands.Action.PERIOD, r.action)
    }

    @Test
    fun `insert text for simple punctuation`() {
        assertEquals("\n", VoiceCommands.insertFor(VoiceCommands.Action.NEW_LINE))
        assertEquals(".", VoiceCommands.insertFor(VoiceCommands.Action.PERIOD))
        assertNull(VoiceCommands.insertFor(VoiceCommands.Action.UNDO))
    }
}
