package com.genz.keyboard.voiceflow

import com.genz.keyboard.EN_STRINGS
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Защита от возврата русских строк в английский интерфейс.
 *
 * Сканирует исходники voiceflow на литералы `tr("…")` и требует, чтобы каждый был в EN_STRINGS.
 * Если добавить новую строку и забыть перевод, тест упадёт с её текстом.
 */
class VoiceFlowLocalizationTest {

    private fun voiceflowSources(): List<File> {
        val candidates = listOf(
            File("src/main/java/com/genz/keyboard/voiceflow"),
            File("app/src/main/java/com/genz/keyboard/voiceflow")
        )
        return candidates.firstOrNull { it.isDirectory }?.listFiles { f -> f.extension == "kt" }?.toList()
            ?: emptyList()
    }

    @Test
    fun `every VoiceFlow string has an English translation`() {
        val files = voiceflowSources()
        assertTrue("voiceflow sources not found from ${File(".").absolutePath}", files.isNotEmpty())

        val pattern = Regex("""tr\("([^"]+)"""")
        val missing = sortedSetOf<String>()
        var scanned = 0
        files.forEach { file ->
            file.readText().split('\n').forEach { line ->
                // комментарии не считаем: там русские пояснения
                val code = line.substringBefore("//")
                pattern.findAll(code).forEach { match ->
                    scanned++
                    val key = match.groupValues[1]
                    if (key !in EN_STRINGS) missing.add(key)
                }
            }
        }

        assertTrue("no tr() literals found — the scanner is broken", scanned > 50)
        assertTrue("missing English translations: ${missing.joinToString(" | ")}", missing.isEmpty())
    }

    @Test
    fun `every app string has an English translation`() {
        val root = listOf(
            File("src/main/java/com/genz/keyboard"),
            File("app/src/main/java/com/genz/keyboard")
        ).firstOrNull { it.isDirectory }
        assertTrue("sources not found from ${File(".").absolutePath}", root != null)

        val pattern = Regex("""tr\("([^"]+)"""")
        val missing = sortedSetOf<String>()
        root!!.walkTopDown().filter { it.extension == "kt" && it.name != "I18n.kt" }.forEach { file ->
            file.readText().split('\n').forEach { line ->
                pattern.findAll(line.substringBefore("//")).forEach { m ->
                    if (m.groupValues[1] !in EN_STRINGS) missing.add(m.groupValues[1])
                }
            }
        }
        assertTrue("missing English translations app-wide: ${missing.joinToString(" | ")}", missing.isEmpty())
    }

    @Test
    fun `no english value is still russian`() {
        val cyrillic = Regex("[А-Яа-яЁё]")
        // эти два значения намеренно русские: название языка и пример раскладки
        val allowed = setOf(
            "Русский" to "Русский",
            "Исправить раскладку (dfg → вап)" to "Fix layout (dfg → вап)"
        )
        val leftovers = EN_STRINGS.filter { (key, value) ->
            cyrillic.containsMatchIn(value) && (key to value) !in allowed
        }
        assertTrue(
            "these English strings still contain Russian: ${leftovers.keys.joinToString(" | ")}",
            leftovers.isEmpty()
        )
    }
}
