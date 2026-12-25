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
}
