package com.vasmarfas.card.tools.design

import com.vasmarfas.card.core.parseXml
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SchemeExportTest {
    private val light = listOf(
        "onTertiaryFixedVariant" to Rgba(34, 51, 68),
        "surfaceTint" to Rgba(0x67, 0x50, 0xA4),
    )
    private val dark = listOf(
        "onTertiaryFixedVariant" to Rgba(34, 51, 68),
        "surfaceTint" to Rgba(0xD0, 0xBC, 0xFF, 128),
    )

    @Test
    fun kotlinIncludesOnlySelectedFactories() {
        val both = SchemeExport.files(SchemeFormat.Kotlin, light, dark).getValue("ColorScheme.kt")
        assertTrue("val lightScheme = lightColorScheme(" in both)
        assertTrue("val darkScheme = darkColorScheme(" in both)
        assertTrue("onTertiaryFixedVariant = Color(0xFF223344)," in both)
        assertTrue("surfaceTint = Color(0x80D0BCFF)," in both.substringAfter("val darkScheme"))
        val single = SchemeExport.files(SchemeFormat.Kotlin, light, null).values.single()
        assertFalse("darkColorScheme" in single)
    }

    @Test
    fun darkCssOverridesLightOnlyWhenBothAreSelected() {
        val both = SchemeExport.files(SchemeFormat.Css, light, dark).getValue("colors.css")
        val blocks = both.split("@media (prefers-color-scheme: dark)")
        assertEquals(2, blocks.size)
        assertTrue("--md-sys-color-surface-tint: #6750a4;" in blocks.first())
        assertTrue("--md-sys-color-surface-tint: #d0bcff80;" in blocks.last())
        assertEquals(SchemeExport.css(dark), SchemeExport.files(SchemeFormat.Css, null, dark).values.single())
    }

    @Test
    fun jsonKeepsRoleNamesAndAlpha() {
        val both = SchemeExport.files(SchemeFormat.Json, light, dark).getValue("colors.json")
        val json = Json.parseToJsonElement(both).jsonObject
        assertEquals(setOf("light", "dark"), json.keys)
        assertEquals("#223344", json.getValue("light").jsonObject.getValue("onTertiaryFixedVariant").jsonPrimitive.content)
        assertEquals("#D0BCFF80", json.getValue("dark").jsonObject.getValue("surfaceTint").jsonPrimitive.content)
    }

    @Test
    fun androidUsesMatchingResourceNamesAndArgb() {
        val both = SchemeExport.files(SchemeFormat.Xml, light, dark)
        val day = both.getValue("values/colors.xml")
        val night = both.getValue("values-night/colors.xml")
        assertTrue("<color name=\"md_sys_color_surface_tint\">#FF6750A4</color>" in day)
        assertTrue("<color name=\"md_sys_color_surface_tint\">#80D0BCFF</color>" in night)
        assertTrue("md_sys_color_on_tertiary_fixed_variant" in night)
        assertEquals(mapOf("values-night/colors.xml" to night), SchemeExport.files(SchemeFormat.Xml, null, dark))
    }

    @Test
    fun hexGroupsColorsByTheme() {
        val both = SchemeExport.files(SchemeFormat.Hex, light, dark).getValue("colors.txt")
        assertEquals(
            "[light]\nonTertiaryFixedVariant #223344\nsurfaceTint #6750A4\n\n" +
                "[dark]\nonTertiaryFixedVariant #223344\nsurfaceTint #D0BCFF80",
            both,
        )
    }

    @Test
    fun svgKeepsBothThemesInOneSheet() {
        val svg = parseXml(SchemeExport.files(SchemeFormat.Svg, light, dark).getValue("colors.svg"))
        assertEquals("http://www.w3.org/2000/svg", svg.namespace)
        val panels = svg.children("g")
        assertEquals(2, panels.size)
        assertTrue(panels.first().attr("transform") != panels.last().attr("transform"))
        assertEquals(listOf("Light scheme", "Dark scheme"), panels.map { it.children("text").last().text() })
        assertEquals("#6750A4", panels.first().children("g").last().children("text").last().text())
        assertEquals("#D0BCFF80", panels.last().children("g").last().children("text").last().text())
    }

    @Test
    fun svgEscapesNamesAndChoosesContrastingTextForEachSwatch() {
        val roles = listOf(
            "a & <b>" to Rgba(255, 255, 255),
            "surface" to Rgba(0, 0, 0),
            "primary" to Rgba(60, 200, 150),
        )
        val svg = parseXml(SchemeExport.files(SchemeFormat.Svg, null, roles).values.single())
        val panel = svg.children("g").single()
        val tiles = panel.children("g")
        assertEquals("#000000", panel.child("rect")?.attr("fill"))
        assertEquals(roles.map { it.first }, tiles.map { it.children("text").first().text() })
        assertEquals("#000000", tiles.first().attr("fill"))
        assertEquals("#FFFFFF", tiles[1].attr("fill"))
    }
}
