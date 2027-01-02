package com.genz.keyboard.voiceflow

import com.genz.keyboard.voiceflow.CloudFailureRules.Reason
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudFailureRulesTest {

    @Test
    fun `authentication failures are recognised`() {
        assertEquals(Reason.AUTH, CloudFailureRules.classify(401))
        assertEquals(Reason.AUTH, CloudFailureRules.classify(403))
    }

    @Test
    fun `wrong endpoint is recognised`() {
        assertEquals(Reason.NOT_FOUND, CloudFailureRules.classify(404))
        assertEquals(Reason.NOT_FOUND, CloudFailureRules.classify(405))
    }

    @Test
    fun `rate limit and server errors are separate`() {
        assertEquals(Reason.RATE_LIMIT, CloudFailureRules.classify(429))
        assertEquals(Reason.SERVER, CloudFailureRules.classify(500))
        assertEquals(Reason.SERVER, CloudFailureRules.classify(503))
    }

    @Test
    fun `other client errors are request problems`() {
        assertEquals(Reason.REQUEST, CloudFailureRules.classify(400))
        assertEquals(Reason.REQUEST, CloudFailureRules.classify(413))
    }

    @Test
    fun `unexpected codes fall back to unknown`() {
        assertEquals(Reason.UNKNOWN, CloudFailureRules.classify(0))
        assertEquals(Reason.UNKNOWN, CloudFailureRules.classify(302))
    }
}
