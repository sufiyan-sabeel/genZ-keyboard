package com.genz.keyboard.voiceflow

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Привязка вставки к живому сервису.
 *
 * Устройство показало: распознавание работает, а текст в поле не попадает. Причина — контроллер
 * держал лямбду старого сервиса, у которого InputConnection уже null. Здесь закреплено правило:
 * вставлять можно только через текущую привязку, и отвязанный хост не притворяется, что вставил.
 */
class VoiceFlowHostTest {

    @After
    fun tearDown() {
        VoiceFlowHost.unbind()
    }

    @Test
    fun `insert goes through the current binding`() {
        var received: String? = null
        VoiceFlowHost.bind(insert = { text -> received = text; true }, command = {})
        assertTrue(VoiceFlowHost.insert("hello"))
        assertEquals("hello", received)
    }

    @Test
    fun `an unbound host reports failure instead of pretending`() {
        VoiceFlowHost.unbind()
        assertFalse("must not claim success without a live field", VoiceFlowHost.insert("hello"))
        assertFalse(VoiceFlowHost.canInsert())
    }

    @Test
    fun `rebinding replaces the previous service`() {
        var fromOld = 0
        var fromNew = 0
        VoiceFlowHost.bind(insert = { fromOld++; true }, command = {})
        VoiceFlowHost.bind(insert = { fromNew++; true }, command = {})
        VoiceFlowHost.insert("x")
        assertEquals("the stale binding must not be used", 0, fromOld)
        assertEquals(1, fromNew)
    }

    @Test
    fun `a field that refuses the text is reported as a failure`() {
        VoiceFlowHost.bind(insert = { false }, command = {})
        assertFalse(VoiceFlowHost.insert("hello"))
    }

    @Test
    fun `commands follow the same binding`() {
        var action: VoiceCommands.Action? = null
        VoiceFlowHost.bind(insert = { true }, command = { action = it })
        VoiceFlowHost.command(VoiceCommands.Action.NEW_LINE)
        assertEquals(VoiceCommands.Action.NEW_LINE, action)
    }

    @Test
    fun `unbinding silences commands too`() {
        var calls = 0
        VoiceFlowHost.bind(insert = { true }, command = { calls++ })
        VoiceFlowHost.unbind()
        VoiceFlowHost.command(VoiceCommands.Action.PERIOD)
        assertEquals(0, calls)
    }
}
