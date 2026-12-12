package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelMemoryTest {

    @Test
    fun `requirement is one and a half times the model plus headroom`() {
        // размер + половина размера + 256 МиБ запаса, байт в байт
        assertEquals(316_664_465L, WhisperModelManager.requiredBytesFor(32_152_673L))
        assertEquals(357_996_893L, WhisperModelManager.requiredBytesFor(59_707_625L))
        assertEquals(553_563_686L, WhisperModelManager.requiredBytesFor(190_085_487L))
    }

    @Test
    fun `an empty or tiny model still keeps the 256 MiB headroom`() {
        val floor = 256L * 1024 * 1024
        assertTrue(WhisperModelManager.requiredBytesFor(0L) >= floor)
        assertTrue(WhisperModelManager.requiredBytesFor(1024L) >= floor)
    }

    @Test
    fun `bigger models always need more memory`() {
        val tiny = WhisperModelManager.requiredBytesFor(32_152_673L)
        val base = WhisperModelManager.requiredBytesFor(59_707_625L)
        val small = WhisperModelManager.requiredBytesFor(190_085_487L)
        assertTrue(tiny < base && base < small)
    }

    @Test
    fun `catalogue sizes match the pinned hashes of the real files`() {
        val tiny = WhisperModelManager.byId("tiny")
        assertEquals(32_152_673L, tiny.sizeBytes)
        assertEquals("818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7", tiny.sha256)

        val base = WhisperModelManager.byId("base")
        assertEquals(59_707_625L, base.sizeBytes)
        assertEquals("422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898", base.sha256)

        val small = WhisperModelManager.byId("small")
        assertEquals(190_085_487L, small.sizeBytes)
        assertEquals("ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb", small.sha256)
    }

    @Test
    fun `every catalogue entry has a 64 character hash and a download url`() {
        WhisperModelManager.CATALOG.forEach { model ->
            assertEquals(64, model.sha256.length)
            assertTrue(model.sha256.all { it in "0123456789abcdef" })
            assertTrue(model.url.startsWith("https://"))
            assertTrue(model.sizeBytes > 0)
        }
    }

    @Test
    fun `unknown model id falls back to the first entry instead of throwing`() {
        assertEquals(WhisperModelManager.CATALOG.first().id, WhisperModelManager.byId("does-not-exist").id)
    }
}
