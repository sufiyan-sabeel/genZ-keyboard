package com.genz.keyboard.voiceflow

import com.genz.keyboard.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Диагностика не должна противоречить сама себе: скриншоты показывали «whisper.cpp загружен»
 * при выбранном системном движке и «Модель Tiny не скачана» при sherpa.
 */
class VoiceDiagnosticsTest {

    private fun input(
        engine: VoiceEngineKind,
        whisperLoaded: Boolean = true,
        sherpaAbi: Boolean = true,
        sherpaLoaded: Boolean = true,
        model: String? = "Tiny",
        modelInstalled: Boolean = true,
        memory: Boolean = true,
        mic: Boolean = true
    ) = VoiceDiagnostics.Input(
        engine, whisperLoaded, sherpaAbi, sherpaLoaded, model, modelInstalled, memory, 301, 1102, mic
    )

    private fun titles(rows: List<VoiceDiagnostics.Row>) = rows.map { it.title }

    @Test
    fun `system engine says nothing about whisper or models`() {
        val rows = VoiceDiagnostics.rows(input(VoiceEngineKind.SYSTEM))
        val all = titles(rows).joinToString(" ")
        assertFalse("must not mention whisper: $all", all.contains("whisper"))
        assertFalse("must not mention a model: $all", all.contains("Tiny"))
        assertEquals(2, rows.size) // движок + микрофон
    }

    @Test
    fun `sherpa engine reports sherpa, never whisper`() {
        val rows = VoiceDiagnostics.rows(input(VoiceEngineKind.SHERPA, model = "Moonshine Tiny"))
        val all = titles(rows).joinToString(" ")
        assertTrue(all.contains("sherpa-onnx"))
        assertFalse("must not mention whisper: $all", all.contains("whisper"))
        assertTrue(all.contains("Moonshine Tiny"))
    }

    @Test
    fun `whisper engine reports whisper and its own model`() {
        val rows = VoiceDiagnostics.rows(input(VoiceEngineKind.LOCAL, model = "Base"))
        val all = titles(rows).joinToString(" ")
        assertTrue(all.contains("whisper.cpp"))
        assertTrue(all.contains("Base"))
    }

    @Test
    fun `a missing library is shown as a failure, not as loaded`() {
        val rows = VoiceDiagnostics.rows(input(VoiceEngineKind.SHERPA, sherpaLoaded = false))
        val library = rows.first { it.kind == VoiceDiagnostics.Row.Kind.LIBRARY }
        assertFalse(library.ok)
        assertFalse(library.title.contains(tr("загружен")))
    }

    @Test
    fun `an unsupported abi is explained`() {
        val rows = VoiceDiagnostics.rows(input(VoiceEngineKind.SHERPA, sherpaAbi = false))
        val library = rows.first { it.kind == VoiceDiagnostics.Row.Kind.LIBRARY }
        assertFalse(library.ok)
        assertTrue(library.detail?.contains("arm64") == true)
    }

    @Test
    fun `cloud needs no model and no memory row`() {
        val rows = VoiceDiagnostics.rows(input(VoiceEngineKind.CLOUD))
        assertTrue(rows.none { it.kind == VoiceDiagnostics.Row.Kind.MODEL })
        assertTrue(rows.none { it.kind == VoiceDiagnostics.Row.Kind.MEMORY })
    }

    @Test
    fun `summary names the first blocking reason`() {
        val noModel = VoiceDiagnostics.rows(input(VoiceEngineKind.SHERPA, modelInstalled = false))
        assertEquals(tr("Нужно скачать модель"), VoiceDiagnostics.summary(noModel))

        val noLib = VoiceDiagnostics.rows(input(VoiceEngineKind.SHERPA, sherpaLoaded = false))
        assertEquals(tr("Движок недоступен в этой сборке"), VoiceDiagnostics.summary(noLib))

        val ok = VoiceDiagnostics.rows(input(VoiceEngineKind.SHERPA))
        assertEquals(tr("Готово к диктовке"), VoiceDiagnostics.summary(ok))
    }

    @Test
    fun `a missing microphone alone does not block the summary`() {
        val rows = VoiceDiagnostics.rows(input(VoiceEngineKind.LOCAL, mic = false))
        assertEquals(tr("Готово к диктовке"), VoiceDiagnostics.summary(rows))
        assertTrue(rows.any { it.kind == VoiceDiagnostics.Row.Kind.MICROPHONE && !it.ok })
    }
}
