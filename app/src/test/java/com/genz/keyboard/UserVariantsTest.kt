package com.genz.keyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Свои символы при удержании: разбор, порядок вариантов и главный символ. */
class UserVariantsTest {

    @After
    fun reset() = UserVariants.update(null)

    @Test
    fun `spec parses key equals symbols`() {
        val m = UserVariants.parseSpec("d=$₽€; к=кгҝ")
        assertEquals(listOf("$", "₽", "€"), m["d"])
        assertEquals(listOf("к", "г", "ҝ"), m["к"])
    }

    @Test
    fun `spaces or commas separate symbols`() {
        assertEquals(listOf("$", "₽", "€"), UserVariants.split("$ ₽ €"))
        assertEquals(listOf("$", "₽", "€"), UserVariants.split("$, ₽, €"))
        assertEquals(listOf("$", "₽", "€"), UserVariants.split("$₽€"))
    }

    @Test
    fun `malformed pairs are ignored`() {
        assertTrue(UserVariants.parseSpec("no equals sign; =abc; x=; ab=cd").isEmpty())
    }

    @Test
    fun `primary symbol is the first one`() {
        UserVariants.update("""{"d":["$","₽","€"]}""")
        assertEquals("$", UserVariants.primary("d"))
        assertEquals("$", UserVariants.primary("D"), )
    }

    @Test
    fun `variants put the primary in the middle`() {
        UserVariants.update("""{"d":["$","₽","€"]}""")
        // остальные: ₽, € — главный вставляется в середину
        assertEquals(listOf("₽", "$", "€"), UserVariants.variants("d", upper = false))
    }

    @Test
    fun `uppercase shifts single letters only`() {
        UserVariants.update("""{"к":["ҝ","к"]}""")
        // «ҝ» главный, «к» остаётся: после сдвига получаем [К, Ҝ]
        val upperVariants: List<String> = UserVariants.variants("к", upper = true) ?: emptyList()
        assertEquals(listOf("К", "Ҝ"), upperVariants)
    }

    @Test
    fun `a key without its own set falls back to nothing`() {
        UserVariants.update("""{"d":["$"]}""")
        assertFalse(UserVariants.has("x"))
        assertNull(UserVariants.variants("x", upper = false))
        assertNull(UserVariants.primary("x"))
    }

    @Test
    fun `update with the same string does not rebuild`() {
        UserVariants.update("""{"d":["$"]}""")
        val first = UserVariants.map
        UserVariants.update("""{"d":["$"]}""")
        assertTrue("same json must keep the same map instance", first === UserVariants.map)
    }

    @Test
    fun `empty or broken json is an empty map`() {
        UserVariants.update("")
        assertTrue(UserVariants.map.isEmpty())
        UserVariants.update("not json at all")
        assertTrue(UserVariants.map.isEmpty())
    }

    @Test
    fun `format spec round trips through parse`() {
        val m = mapOf("d" to listOf("$", "₽"), "к" to listOf("ҝ"))
        assertEquals(m, UserVariants.parseSpec(UserVariants.formatSpec(m)))
    }

    // --- аудит спринта 2: проверка ввода, правка, удаление символов ---

    @Test
    fun `validate rejects an empty spec`() {
        assertEquals(UserVariants.SpecError.EMPTY, UserVariants.validate("   "))
    }

    @Test
    fun `validate requires an equals sign`() {
        assertEquals(UserVariants.SpecError.NO_EQUALS, UserVariants.validate("d $ ₽"))
    }

    @Test
    fun `validate requires a single letter or digit as the key`() {
        assertEquals(UserVariants.SpecError.BAD_KEY, UserVariants.validate("ab = cd"))
        assertEquals(UserVariants.SpecError.BAD_KEY, UserVariants.validate("  = $"))
        // цифра — тоже допустимая клавиша
        assertNull(UserVariants.validate("1 = 2"))
        assertNull(UserVariants.validate("d = $"))
    }

    @Test
    fun `validate requires at least one symbol`() {
        assertEquals(UserVariants.SpecError.NO_SYMBOLS, UserVariants.validate("d = "))
        assertEquals(UserVariants.SpecError.NO_SYMBOLS, UserVariants.validate("d ="))
    }

    @Test
    fun `a valid spec passes`() {
        assertNull(UserVariants.validate("d = $ ₽ €"))
        assertNull(UserVariants.validate("к=кгҝ"))
        assertNull(UserVariants.validate("e = é è"))
    }

    @Test
    fun `upsert adds a new key and replaces an existing one`() {
        var m = UserVariants.upsertMap(emptyMap(), "d", listOf("$", "₽"))
        assertEquals(listOf("$", "₽"), m["d"])
        m = UserVariants.upsertMap(m, "D", listOf("€"))
        assertEquals(listOf("€"), m["d"])
        assertEquals(1, m.size)
    }

    @Test
    fun `upsert drops duplicates, blanks and anything past the cap`() {
        val many = (1..30).map { "s$it" } + listOf(" ", "s1")
        val m = UserVariants.upsertMap(emptyMap(), "d", many)
        assertEquals(UserVariants.MAX_SYMBOLS, m.getValue("d").size)
        assertFalse(m.getValue("d").contains(" "))
    }

    @Test
    fun `upsert ignores an empty key or an empty symbol list`() {
        assertTrue(UserVariants.upsertMap(emptyMap(), "", listOf("$")).isEmpty())
        assertTrue(UserVariants.upsertMap(emptyMap(), "d", emptyList()).isEmpty())
    }

    @Test
    fun `removing one symbol keeps the rest`() {
        val m = mapOf("d" to listOf("$", "₽", "€"))
        assertEquals(listOf("$", "€"), UserVariants.removeSymbolMap(m, "d", "₽")["d"])
    }

    @Test
    fun `removing the last symbol removes the key`() {
        val m = mapOf("d" to listOf("$"))
        assertTrue(UserVariants.removeSymbolMap(m, "d", "$").isEmpty())
    }

    @Test
    fun `removing an unknown key or symbol changes nothing`() {
        val m = mapOf("d" to listOf("$"))
        assertEquals(m, UserVariants.removeSymbolMap(m, "x", "$"))
        assertEquals(m, UserVariants.removeSymbolMap(m, "d", "?"))
        assertEquals(m, UserVariants.removeKeyMap(m, "x"))
    }

    @Test
    fun `emoji survive split and round trip`() {
        assertEquals(listOf("😀", "🎉"), UserVariants.split("😀🎉"))
        val m = UserVariants.upsertMap(emptyMap(), "d", UserVariants.split("😀 🎉"))
        assertEquals(listOf("😀", "🎉"), m["d"])
        assertEquals(m, UserVariants.parseSpec(UserVariants.formatSpec(m)))
    }

    @Test
    fun `a single symbol set still produces one variant`() {
        UserVariants.update("""{"d":["$"]}""")
        assertEquals(listOf("$"), UserVariants.variants("d", upper = false))
        assertEquals("$", UserVariants.primary("d"))
    }
}
