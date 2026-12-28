package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudEndpointRulesTest {

    @Test
    fun onlyHttpsWithAHostIsAccepted() {
        assertTrue(CloudEndpointRules.isSecureBaseUrl("https://stt.example.com/v1"))
        assertTrue(CloudEndpointRules.isSecureBaseUrl("HTTPS://stt.example.com"))
        assertFalse(CloudEndpointRules.isSecureBaseUrl("http://stt.example.com/v1"))
        assertFalse(CloudEndpointRules.isSecureBaseUrl("stt.example.com"))
        assertFalse(CloudEndpointRules.isSecureBaseUrl("https://"))
        assertFalse(CloudEndpointRules.isSecureBaseUrl(""))
        assertFalse(CloudEndpointRules.isSecureBaseUrl("ftp://stt.example.com"))
    }

    @Test
    fun overrideGetsOnlyTheKeySavedForThatServer() {
        val saved = listOf(
            "https://other.example.com/v1" to "other-key",
            "https://stt.example.com/v1" to "stt-key"
        )
        assertEquals("stt-key", CloudEndpointRules.keyForOverride("https://STT.example.com/v1/", saved))
    }

    @Test
    fun overrideWithNoMatchingSavedServiceSendsNoKey() {
        val saved = listOf("https://other.example.com/v1" to "other-key")
        assertEquals("", CloudEndpointRules.keyForOverride("https://stt.example.com/v1", saved))
        assertEquals("", CloudEndpointRules.keyForOverride("https://stt.example.com/v1", emptyList()))
    }

    @Test
    fun differentPathOrPortIsADifferentServer() {
        assertFalse(CloudEndpointRules.sameServer("https://a.example.com/v1", "https://a.example.com/v2"))
        assertFalse(CloudEndpointRules.sameServer("https://a.example.com:8443/v1", "https://a.example.com/v1"))
        assertTrue(CloudEndpointRules.sameServer("https://a.example.com/v1/", "https://a.example.com/v1"))
    }
}
