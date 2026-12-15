package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Манифест моделей sherpa: размеры и SHA-256 закреплены в коде и сверяются здесь.
 * Хеши взяты из поля `digest` ассетов GitHub Releases, а не вычислены из скачанного файла.
 */
class SherpaManifestTest {

    @Test
    fun `every model has a pinned 64 character sha256`() {
        SherpaModelManager.CATALOG.forEach { model ->
            assertEquals("${model.id}: wrong hash length", 64, model.sha256.length)
            assertTrue("${model.id}: hash is not lowercase hex", model.sha256.all { it in "0123456789abcdef" })
        }
    }

    @Test
    fun `download sizes are positive and below the disk size`() {
        SherpaModelManager.CATALOG.forEach { model ->
            assertTrue("${model.id}: download size", model.downloadBytes > 0)
            assertTrue("${model.id}: disk size should exceed the compressed archive", model.diskBytes > model.downloadBytes)
        }
    }

    @Test
    fun `each model declares the languages it can transcribe`() {
        SherpaModelManager.CATALOG.forEach { model ->
            assertTrue("${model.id}: no languages", model.languageCodes.isNotEmpty())
            assertTrue("${model.id}: language codes must be lowercase", model.languageCodes.all { it == it.lowercase() })
        }
    }

    @Test
    fun `known hashes match the published assets`() {
        val moonshine = SherpaModelManager.byId("moonshine-tiny")
        assertEquals("9ec31b342d8fa3240c3b81b8f82e1cf7e3ac467c93ca5a999b741d5887164f8d", moonshine.sha256)
        assertEquals(29_858_559L, moonshine.downloadBytes)

        val parakeet = SherpaModelManager.byId("parakeet-110m")
        assertEquals("17f945007b52ccd8b7200ffc7c5652e9e8e961dfdf479cefcabd06cf5703630b", parakeet.sha256)
        assertEquals(104_337_827L, parakeet.downloadBytes)
    }

    @Test
    fun `memory requirement grows with model size`() {
        val small = SherpaModelManager.requiredBytesFor(SherpaModelManager.byId("moonshine-tiny"))
        val big = SherpaModelManager.requiredBytesFor(SherpaModelManager.byId("parakeet-110m"))
        assertTrue(small < big)
        assertTrue(small > 192L * 1024 * 1024)
    }
}
