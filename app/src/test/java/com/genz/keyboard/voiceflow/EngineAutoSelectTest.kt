package com.genz.keyboard.voiceflow

import com.genz.keyboard.voiceflow.EngineAutoSelect.Candidate
import com.genz.keyboard.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineAutoSelectTest {

    private fun c(
        engine: VoiceEngineKind,
        model: String,
        installed: Boolean,
        mem: Boolean = true,
        lang: Boolean = true,
        abi: Boolean = true
    ) = Candidate(engine, model, installed, mem, lang, abi)

    @Test
    fun `nothing installed means no engine`() {
        val list = listOf(
            c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = false),
            c(VoiceEngineKind.LOCAL, "tiny", installed = false)
        )
        assertNull(EngineAutoSelect.choose(list))
        assertEquals(tr("Ни одна модель не скачана"), EngineAutoSelect.explain(list))
    }

    @Test
    fun `installed but low memory is not usable`() {
        val list = listOf(c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = true, mem = false))
        assertNull(EngineAutoSelect.choose(list))
        assertEquals(tr("Для скачанных моделей не хватает памяти"), EngineAutoSelect.explain(list))
    }

    @Test
    fun `sherpa wins when both engines are ready`() {
        val list = listOf(
            c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = true),
            c(VoiceEngineKind.LOCAL, "tiny", installed = true)
        )
        assertEquals(VoiceEngineKind.SHERPA, EngineAutoSelect.choose(list)?.engine)
    }

    @Test
    fun `falls back to whisper when sherpa has no model`() {
        val list = listOf(
            c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = false),
            c(VoiceEngineKind.LOCAL, "tiny", installed = true)
        )
        val chosen = EngineAutoSelect.choose(list)
        assertEquals(VoiceEngineKind.LOCAL, chosen?.engine)
        assertEquals("tiny", chosen?.modelId)
    }

    @Test
    fun `order inside a catalogue is respected`() {
        val list = listOf(
            c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = false),
            c(VoiceEngineKind.SHERPA, "parakeet-110m", installed = true)
        )
        assertEquals("parakeet-110m", EngineAutoSelect.choose(list)?.modelId)
    }

    @Test
    fun `usable requires both flags`() {
        assertTrue(c(VoiceEngineKind.LOCAL, "tiny", true, true).usable)
        assertTrue(!c(VoiceEngineKind.LOCAL, "tiny", true, false).usable)
        assertTrue(!c(VoiceEngineKind.LOCAL, "tiny", false, true).usable)
    }

    @Test
    fun `empty catalogue explains itself`() {
        assertEquals(tr("Нет ни одной поддерживаемой модели"), EngineAutoSelect.explain(emptyList()))
    }

    @Test
    fun `a model in the wrong language is skipped`() {
        val list = listOf(
            c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = true, lang = false),
            c(VoiceEngineKind.LOCAL, "tiny", installed = true)
        )
        assertEquals(VoiceEngineKind.LOCAL, EngineAutoSelect.choose(list)?.engine)
    }

    @Test
    fun `no language support anywhere explains itself`() {
        val list = listOf(c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = true, lang = false))
        assertEquals(tr("Скачанные модели не поддерживают выбранный язык"), EngineAutoSelect.explain(list))
    }

    @Test
    fun `an engine missing from this ABI is skipped`() {
        val list = listOf(
            c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = true, abi = false),
            c(VoiceEngineKind.LOCAL, "tiny", installed = true)
        )
        assertEquals(VoiceEngineKind.LOCAL, EngineAutoSelect.choose(list)?.engine)
    }

    @Test
    fun `no engine for this ABI explains itself`() {
        val list = listOf(c(VoiceEngineKind.SHERPA, "moonshine-tiny", installed = true, abi = false))
        assertEquals(tr("Движки недоступны на этом устройстве"), EngineAutoSelect.explain(list))
    }
}
