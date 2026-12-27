package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Test

/** Жесты записи: кто начинает, кто останавливает, что делает отпускание. */
class RecordingGestureTest {

    @Test
    fun `tap mode starts and stops on press`() {
        assertEquals(RecordingGesture.Action.START, RecordingGesture.onPress(RecordingMode.TAP, false, false))
        assertEquals(RecordingGesture.Action.STOP, RecordingGesture.onPress(RecordingMode.TAP, true, false))
    }

    @Test
    fun `release does nothing in tap and lock modes`() {
        assertEquals(RecordingGesture.Action.NONE, RecordingGesture.onRelease(RecordingMode.TAP, true))
        assertEquals(RecordingGesture.Action.NONE, RecordingGesture.onRelease(RecordingMode.LOCK, true))
    }

    @Test
    fun `hold mode starts on press and stops on release`() {
        assertEquals(RecordingGesture.Action.START, RecordingGesture.onHoldStart(RecordingMode.HOLD, false))
        assertEquals(RecordingGesture.Action.STOP, RecordingGesture.onRelease(RecordingMode.HOLD, true))
    }

    @Test
    fun `hold mode does not start twice`() {
        assertEquals(RecordingGesture.Action.NONE, RecordingGesture.onHoldStart(RecordingMode.HOLD, true))
    }

    @Test
    fun `hold mode never stops on a tap that is not recording`() {
        assertEquals(RecordingGesture.Action.NONE, RecordingGesture.onRelease(RecordingMode.HOLD, false))
    }

    @Test
    fun `a paused recording resumes on press`() {
        assertEquals(RecordingGesture.Action.RESUME, RecordingGesture.onPress(RecordingMode.TAP, true, true))
    }

    @Test
    fun `mode ids round trip and unknown falls back to tap`() {
        RecordingMode.entries.forEach { assertEquals(it, RecordingMode.from(it.id)) }
        assertEquals(RecordingMode.TAP, RecordingMode.from("nonsense"))
        assertEquals(RecordingMode.TAP, RecordingMode.from(null))
    }
}
