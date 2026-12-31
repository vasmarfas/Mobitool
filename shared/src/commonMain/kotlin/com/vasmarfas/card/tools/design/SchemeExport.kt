package com.vasmarfas.card.tools.design

import com.vasmarfas.card.core.XmlBuilder
import com.vasmarfas.card.tools.developer.JsonTools
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class SchemeFormat { Kotlin, Css, Json, Xml, Hex, Svg }

object SchemeExport {
    fun files(
        format: SchemeFormat,
        light: List<Pair<String, Rgba>>?,
        dark: List<Pair<String, Rgba>>?,
    ): Map<String, String> {
        val schemes = buildMap {
            if (light != null) put("light", light)
            if (dark != null) put("dark", dark)
        }
        if (schemes.isEmpty()) return emptyMap()
        return when (format) {
            SchemeFormat.Kotlin -> mapOf("ColorScheme.kt" to buildString {
                if (dark != null) appendLine("import androidx.compose.material3.darkColorScheme")
                if (light != null) appendLine("import androidx.compose.material3.lightColorScheme")
                appendLine("import androidx.compose.ui.graphics.Color")
                schemes.forEach { (mode, roles) ->
                    append("\nval ${mode}Scheme = ").appendLine(kotlin(mode == "dark", roles))
                }
            })
            SchemeFormat.Css -> mapOf("colors.css" to buildString {
                append(css(schemes.values.first()))
                if (light != null && dark != null) {
                    append("\n\n@media (prefers-color-scheme: dark) {\n")
                    append(css(dark).prependIndent("    ")).append("\n}")
                }
            })
            SchemeFormat.Json -> {
                val json = JsonObject(schemes.mapValues { (_, roles) ->
                    JsonObject(roles.associate { (name, color) -> name to JsonPrimitive(color.hexValue()) })
                })
                mapOf("colors.json" to JsonTools.format(json, 2))
            }
            SchemeFormat.Xml -> buildMap {
                if (light != null) put("values/colors.xml", xml(light))
                if (dark != null) put("values-night/colors.xml", xml(dark))
            }
            SchemeFormat.Hex -> mapOf("colors.txt" to schemes.entries.joinToString("\n\n") { (mode, roles) ->
                roles.joinToString("\n", prefix = "[$mode]\n") { (name, color) -> "$name ${color.hexValue()}" }
            })
            SchemeFormat.Svg -> mapOf("colors.svg" to svg(schemes))
        }
    }

    private fun Rgba.hexValue(): String = hex(withAlpha = a != 255)

    fun kotlin(dark: Boolean, roles: List<Pair<String, Rgba>>): String = buildString {
        append(if (dark) "darkColorScheme(\n" else "lightColorScheme(\n")
        roles.forEach { (name, color) ->
            append("    ").append(name).append(" = ").append(color.composeLiteral).append(",\n")
        }
        append(")")
    }

    fun css(roles: List<Pair<String, Rgba>>): String = buildString {
        append(":root {\n")
        roles.forEach { (name, color) ->
            append("    --md-sys-color-").append(kebab(name)).append(": ").append(color.hexValue().lowercase()).append(";\n")
        }
        append("}")
    }

    private fun xml(roles: List<Pair<String, Rgba>>): String {
        val xml = XmlBuilder().text("\n").start("resources")
        roles.forEach { (name, color) ->
            val id = kebab(name).replace('-', '_')
            xml.text("\n    ").leaf("color", color.androidHex, "name" to "md_sys_color_$id")
        }
        return xml.text("\n").end().toString()
    }

    private fun svg(schemes: Map<String, List<Pair<String, Rgba>>>): String {
        val count = schemes.values.maxOf { it.size }
        val columns = count.coerceIn(2, 4)
        val rows = (count + columns - 1) / columns
        val panelWidth = columns * 264 + 52
        val width = panelWidth * schemes.size
        val height = rows * 88 + 116
        val black = Rgba(0, 0, 0)
        val white = Rgba(255, 255, 255)
        fun ink(color: Rgba) = if (Wcag.ratio(black, color) > Wcag.ratio(white, color)) black else white

        val svg = XmlBuilder(declaration = false).start(
            "svg", "xmlns" to "http://www.w3.org/2000/svg", "viewBox" to "0 0 $width $height",
            "width" to "$width", "height" to "$height", "font-family" to "Arial, sans-serif",
        )
        svg.leaf("title", "Material 3 color schemes")
        schemes.entries.forEachIndexed { index, (mode, roles) ->
            val colors = roles.toMap()
            val surface = colors["surface"] ?: if (mode == "dark") black else white
            val foreground = colors["onSurface"]?.takeIf { Wcag.check(it, surface).aaNormal } ?: ink(surface)
            val title = if (mode == "dark") "Dark scheme" else "Light scheme"
            svg.text("\n").start("g", "transform" to "translate(${index * panelWidth} 0)", "fill" to foreground.hex())
            svg.leaf("rect", null, "width" to "$panelWidth", "height" to "$height", "fill" to surface.hex())
            svg.leaf("text", "MATERIAL 3", "x" to "32", "y" to "36", "font-size" to "14", "letter-spacing" to "2")
            svg.leaf("text", title, "x" to "32", "y" to "72", "font-size" to "32", "font-weight" to "bold")
            listOf("primary", "secondary", "tertiary").mapNotNull { colors[it] }.forEachIndexed { i, color ->
                svg.leaf(
                    "circle", null, "cx" to "${panelWidth - 118 + i * 32}", "cy" to "50",
                    "r" to "22", "fill" to color.hex(), "stroke" to surface.hex(), "stroke-width" to "3",
                )
            }
            roles.forEachIndexed { i, (name, color) ->
                val x = 32 + i % columns * 264
                val y = 96 + i / columns * 88
                val label = ink(Wcag.over(color, surface)).hex()
                svg.text("\n").start("g", "transform" to "translate($x $y)", "fill" to label)
                svg.leaf(
                    "rect", null, "width" to "252", "height" to "76", "rx" to "14",
                    "fill" to color.hex(), "fill-opacity" to color.alphaFraction.toString(),
                    "stroke" to label, "stroke-opacity" to "0.16",
                )
                svg.leaf("text", name, "x" to "16", "y" to "31", "font-size" to "16", "font-weight" to "bold")
                svg.leaf("text", color.hexValue(), "x" to "16", "y" to "57", "font-size" to "16", "font-family" to "monospace")
                svg.end()
            }
            svg.end()
        }
        return svg.end().toString()
    }

    fun kebab(name: String): String = buildString {
        name.forEachIndexed { i, c ->
            if (c.isUpperCase()) {
                if (i > 0) append('-')
                append(c.lowercaseChar())
            } else {
                append(c)
            }
        }
    }
}
