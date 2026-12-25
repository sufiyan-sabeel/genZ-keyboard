package com.genz.keyboard.voiceflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Журнал диагностики: то, что уехало с телефона пустым файлом, больше не может потеряться.
 * Здесь проверяется настоящая запись на диск — через тот же код, что работает в приложении.
 */
class VoiceFlowDiagnosticsJournalTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val stamp = Regex("""^\d{2}:\d{2}:\d{2}\.\d{3}\s""")

    @Test
    fun `app start is written to disk on init`() {
        val dir = tmp.newFolder()
        VoiceFlowDiagnostics.initAt(dir, "1.1.0-beta.3-debug (15)")
        val file = java.io.File(dir, "voiceflow-journal.log")
        assertTrue("journal file must exist", file.isFile)
        assertTrue(file.readText().contains("app start"))
        assertTrue(file.readText().contains("version=1.1.0-beta.3-debug (15)"))
    }

    @Test
    fun `events survive closing and reopening the app`() {
        val dir = tmp.newFolder()
        VoiceFlowDiagnostics.initAt(dir, "v1")
        VoiceFlowDiagnostics.log("audio: captured", "ms=3200 samples=51200")
        VoiceFlowDiagnostics.log("transcribe: done", "engine=sherpa ms=940 chars=41")

        // приложение закрылось и открылось: тот же каталог, новый init
        VoiceFlowDiagnostics.initAt(dir, "v1")

        val snapshot = VoiceFlowDiagnostics.snapshot()
        assertTrue("previous events must still be there", snapshot.any { it.contains("audio: captured") })
        assertTrue(snapshot.any { it.contains("transcribe: done") })
        assertEquals("two launches -> two app start lines", 2, snapshot.count { it.contains("app start") })
    }

    @Test
    fun `every line carries a timestamp`() {
        val dir = tmp.newFolder()
        VoiceFlowDiagnostics.initAt(dir, "v1")
        VoiceFlowDiagnostics.log("insert", "ok chars=12")
        val lines = VoiceFlowDiagnostics.snapshot()
        assertTrue(lines.isNotEmpty())
        lines.forEach { assertTrue("no timestamp in: $it", stamp.containsMatchIn(it)) }
    }

    @Test
    fun `the five pipeline stages are recorded as distinct events`() {
        val dir = tmp.newFolder()
        VoiceFlowDiagnostics.initAt(dir, "v1")
        VoiceFlowDiagnostics.log("record: denied", "mic permission missing")
        VoiceFlowDiagnostics.log("audio: captured", "ms=100 samples=1600")
        VoiceFlowDiagnostics.log("transcribe: start", "engine=sherpa model=moonshine-tiny")
        VoiceFlowDiagnostics.log("enhance: done", "mode=clean ai=false changed=true")
        VoiceFlowDiagnostics.log("insert", "ok chars=12")

        val all = VoiceFlowDiagnostics.snapshot().joinToString("\n")
        listOf("record:", "audio:", "transcribe:", "enhance:", "insert").forEach {
            assertTrue("missing stage $it", all.contains(it))
        }
    }

    @Test
    fun `the journal is capped so the file cannot grow without bound`() {
        val dir = tmp.newFolder()
        VoiceFlowDiagnostics.initAt(dir, "v1")
        repeat(600) { VoiceFlowDiagnostics.log("transcribe: start", "n=$it") }
        val snapshot = VoiceFlowDiagnostics.snapshot()
        assertTrue("must be capped", snapshot.size <= 400)
        assertTrue("newest event must be kept", snapshot.last().contains("n=599"))
    }
}
