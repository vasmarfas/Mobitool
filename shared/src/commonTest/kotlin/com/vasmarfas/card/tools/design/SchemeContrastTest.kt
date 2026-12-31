package com.vasmarfas.card.tools.design

import com.vasmarfas.card.ui.theme.appColorScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SchemeContrastTest {
    @Test
    fun bothThemesCoverTextRolesAndListWeakestPairsFirst() {
        for (dark in listOf(false, true)) {
            val colors = schemeRoles(appColorScheme(0xFF6750A4, dark)).toMap()
            val pairs = schemeContrastPairs(colors)
            val names = pairs.map { it.text to it.background }.toSet()
            assertEquals(44, names.size)
            assertEquals(names.size, pairs.size)
            assertTrue("onPrimary" to "primary" in names)
            assertTrue("onTertiaryFixedVariant" to "tertiaryFixedDim" in names)
            assertTrue("onSurfaceVariant" to "surfaceContainerHighest" in names)
            assertTrue("inverseOnSurface" to "inverseSurface" in names)
            assertTrue(pairs.zipWithNext().all { (a, b) -> a.check.ratio <= b.check.ratio })
        }
    }

    @Test
    fun nearMissNeverDisplaysAsPassing() {
        val colors = mapOf("primary" to Rgba(21, 138, 0), "surface" to Rgba(255, 255, 255))
        val pair = SchemePair("primary", "surface", colors)
        assertFalse(pair.check.aaNormal)
        assertEquals("primary #158A00 / surface #FFFFFF  4.49:1  AA fail", pair.report("fail"))
    }

    @Test
    fun customPairShowsHighestPassingGrade() {
        val colors = mapOf("a" to Rgba(0, 0, 0), "b" to Rgba(255, 255, 255), "c" to Rgba(118, 118, 118))
        assertEquals("AAA", SchemePair("a", "b", colors).grade("fail"))
        assertEquals("AA", SchemePair("b", "c", colors).grade("fail"))
        assertEquals("AA fail", SchemePair("a", "a", colors).grade("fail"))
    }
}
