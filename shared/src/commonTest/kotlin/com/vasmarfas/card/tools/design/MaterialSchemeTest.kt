package com.vasmarfas.card.tools.design

import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.toDynamicScheme
import com.materialkolor.toColorScheme
import com.vasmarfas.card.core.ZipArchive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MaterialSchemeTest {
    private val seed = Color(0xFF6750A4)
    private val light = schemeRoles(dynamicColorScheme(seedColor = seed, isDark = false))
    private val dark = schemeRoles(dynamicColorScheme(seedColor = seed, isDark = true))

    @Test
    fun allRolesHaveUniqueNamesAndMatchTheirScheme() {
        for (style in PaletteStyle.entries) {
            for (night in listOf(false, true)) {
                val expected = dynamicColorScheme(seedColor = seed, isDark = night, style = style)
                val generated = seed.toDynamicScheme(night, style).toColorScheme()
                val roles = schemeRoles(generated)
                assertEquals(48, roles.size)
                assertEquals(48, roles.toMap().size)
                assertEquals(schemeRoles(expected), roles)
                assertEquals(expected.primaryFixed.toRgba(), roles.toMap()["primaryFixed"])
                assertEquals(expected.surfaceTint.toRgba(), roles.toMap()["surfaceTint"])
                assertTrue(roles.all { it.second.a == 255 })
            }
        }
        assertNotEquals(light, dark)
    }

    @Test
    fun androidResourcesOverrideComposeOnlyWhenAvailable() {
        assertEquals(159, systemColorNames.size)
        val colors = mapOf(
            "system_error_light" to Color.Blue,
            "system_inverse_on_surface_dark" to Color.Green,
            "system_primary_fixed" to Color.Red,
            "system_accent1_500" to Color.Cyan,
            "system_palette_key_color_primary_dark" to Color.Magenta,
        )
        val day = light.withSystemColors(colors, false).toMap()
        val night = dark.withSystemColors(colors, true).toMap()
        assertEquals(Color.Blue.toRgba(), day["error"])
        assertEquals(dark.toMap()["error"], night["error"])
        assertEquals(Color.Green.toRgba(), night["inverseOnSurface"])
        assertEquals(Color.Red.toRgba(), day["primaryFixed"])
        assertEquals(day["primaryFixed"], night["primaryFixed"])
        assertEquals(listOf("primary" to Color.Magenta.toRgba()), systemKeyColors(colors, true))
        assertTrue(systemKeyColors(colors, false).isEmpty())
        assertEquals("system_accent1_500 #00FFFF", systemTones(colors).asText())
        assertEquals(light, light.withSystemColors(emptyMap(), false))
    }

    @Test
    fun jsonRestoresSingleOrBothSchemes() {
        for (themes in listOf(MaterialSchemes(light, null), MaterialSchemes(null, dark), MaterialSchemes(light, dark))) {
            val json = SchemeExport.files(SchemeFormat.Json, themes.light, themes.dark).values.single()
            assertEquals(themes, parseMaterialSchemes(json))
        }
    }

    @Test
    fun rejectPartialOrInvalidImports() {
        val json = SchemeExport.files(SchemeFormat.Json, light, dark).values.single()
        for (broken in listOf("", "[]", "{}", "{", """{"dark":null}""", """{"light":{"primary":"#FFFFFF"}}""")) {
            assertNull(parseMaterialSchemes(broken))
        }
        assertNull(parseMaterialSchemes(json.replaceFirst("primaryFixed", "other")))
        for (value in listOf("purple", "#ff00ff33", "#0xffff", "#0X0000", "#0000  ", "#GG0000", "005566")) {
            assertNull(parseMaterialSchemes(json.replaceFirst(dark.first().second.hex(), value)))
        }
    }

    @Test
    fun zipContainsAllFormatsAndTonalPalettes() {
        val tones = seed.toDynamicScheme(false, PaletteStyle.TonalSpot).tones()
        assertEquals(6, tones.size)
        tones.values.forEach { shades ->
            assertEquals(Color.White, shades.first().second)
            assertEquals(Color.Black, shades.last().second)
            assertTrue(shades.zipWithNext().all { (a, b) -> a.first > b.first })
        }
        val schemes = MaterialSchemes(light, dark)
        val zip = ZipArchive(schemes.archive(tones))
        assertEquals(8, zip.entries.size)
        assertEquals(schemes, parseMaterialSchemes(zip.read("colors.json")!!.decodeToString()))
        assertEquals(tones.asText(), zip.read("tones.txt")!!.decodeToString())
        assertTrue("md_sys_color_primary_fixed" in zip.read("values-night/colors.xml")!!.decodeToString())
        assertNull(ZipArchive(schemes.archive(emptyMap())).read("tones.txt"))
    }
}
