package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceFlowPrivacyTest {

    @Test
    fun passwordFieldBlocksRecordingEvenWithoutIncognito() {
        val m = VoiceFlowPrivacy.mode(isPasswordField = true, isIncognito = false)
        assertEquals(VoiceFlowPrivacy.Mode.PASSWORD, m)
        assertFalse(VoiceFlowPrivacy.allowsRecording(m))
        assertFalse(VoiceFlowPrivacy.allowsNetwork(m))
        assertFalse(VoiceFlowPrivacy.allowsPersistence(m))
    }

    @Test
    fun incognitoKeepsDictationOnDeviceAndUnsaved() {
        val m = VoiceFlowPrivacy.mode(isPasswordField = false, isIncognito = true)
        assertEquals(VoiceFlowPrivacy.Mode.PRIVATE, m)
        assertTrue(VoiceFlowPrivacy.allowsRecording(m))
        assertFalse(VoiceFlowPrivacy.allowsNetwork(m))
        assertFalse(VoiceFlowPrivacy.allowsPersistence(m))
        assertEquals(CleanupMode.LOCAL, VoiceFlowPrivacy.effectiveCleanup(m, CleanupMode.AI))
        assertEquals(CleanupMode.OFF, VoiceFlowPrivacy.effectiveCleanup(m, CleanupMode.OFF))
    }

    @Test
    fun ordinaryFieldAllowsWhatTheUserEnabled() {
        val m = VoiceFlowPrivacy.mode(isPasswordField = false, isIncognito = false)
        assertEquals(VoiceFlowPrivacy.Mode.OPEN, m)
        assertTrue(VoiceFlowPrivacy.allowsNetwork(m))
        assertTrue(VoiceFlowPrivacy.allowsPersistence(m))
        assertEquals(CleanupMode.AI, VoiceFlowPrivacy.effectiveCleanup(m, CleanupMode.AI))
    }
}
