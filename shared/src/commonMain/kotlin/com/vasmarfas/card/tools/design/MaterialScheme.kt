package com.vasmarfas.card.tools.design

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.materialkolor.ktx.toneColor
import com.materialkolor.scheme.DynamicScheme
import com.vasmarfas.card.core.ZipWriter
import com.vasmarfas.card.resources.*
import com.vasmarfas.card.tools.developer.JsonTools
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.StringResource

internal typealias SchemeRoles = List<Pair<String, Rgba>>
internal typealias SchemeTones = Map<String, List<Pair<Int, Color>>>

internal val schemeGroups: Map<StringResource, Map<String, (ColorScheme) -> Color>> = mapOf(
    Res.string.primary to mapOf(
        "primary" to ColorScheme::primary,
        "onPrimary" to ColorScheme::onPrimary,
        "primaryContainer" to ColorScheme::primaryContainer,
        "onPrimaryContainer" to ColorScheme::onPrimaryContainer,
        "primaryFixed" to ColorScheme::primaryFixed,
        "primaryFixedDim" to ColorScheme::primaryFixedDim,
        "onPrimaryFixed" to ColorScheme::onPrimaryFixed,
        "onPrimaryFixedVariant" to ColorScheme::onPrimaryFixedVariant,
    ),
    Res.string.secondary to mapOf(
        "secondary" to ColorScheme::secondary,
        "onSecondary" to ColorScheme::onSecondary,
        "secondaryContainer" to ColorScheme::secondaryContainer,
        "onSecondaryContainer" to ColorScheme::onSecondaryContainer,
        "secondaryFixed" to ColorScheme::secondaryFixed,
        "secondaryFixedDim" to ColorScheme::secondaryFixedDim,
        "onSecondaryFixed" to ColorScheme::onSecondaryFixed,
        "onSecondaryFixedVariant" to ColorScheme::onSecondaryFixedVariant,
    ),
    Res.string.tertiary to mapOf(
        "tertiary" to ColorScheme::tertiary,
        "onTertiary" to ColorScheme::onTertiary,
        "tertiaryContainer" to ColorScheme::tertiaryContainer,
        "onTertiaryContainer" to ColorScheme::onTertiaryContainer,
        "tertiaryFixed" to ColorScheme::tertiaryFixed,
        "tertiaryFixedDim" to ColorScheme::tertiaryFixedDim,
        "onTertiaryFixed" to ColorScheme::onTertiaryFixed,
        "onTertiaryFixedVariant" to ColorScheme::onTertiaryFixedVariant,
    ),
    Res.string.scheme_error to mapOf(
        "error" to ColorScheme::error,
        "onError" to ColorScheme::onError,
        "errorContainer" to ColorScheme::errorContainer,
        "onErrorContainer" to ColorScheme::onErrorContainer,
    ),
    Res.string.surfaces to mapOf(
        "background" to ColorScheme::background,
        "onBackground" to ColorScheme::onBackground,
        "surface" to ColorScheme::surface,
        "onSurface" to ColorScheme::onSurface,
        "surfaceVariant" to ColorScheme::surfaceVariant,
        "onSurfaceVariant" to ColorScheme::onSurfaceVariant,
        "surfaceContainerLowest" to ColorScheme::surfaceContainerLowest,
        "surfaceContainerLow" to ColorScheme::surfaceContainerLow,
        "surfaceContainer" to ColorScheme::surfaceContainer,
        "surfaceContainerHigh" to ColorScheme::surfaceContainerHigh,
        "surfaceContainerHighest" to ColorScheme::surfaceContainerHighest,
        "surfaceBright" to ColorScheme::surfaceBright,
        "surfaceDim" to ColorScheme::surfaceDim,
        "surfaceTint" to ColorScheme::surfaceTint,
    ),
    Res.string.outline_and_inverse to mapOf(
        "outline" to ColorScheme::outline,
        "outlineVariant" to ColorScheme::outlineVariant,
        "inverseSurface" to ColorScheme::inverseSurface,
        "inverseOnSurface" to ColorScheme::inverseOnSurface,
        "inversePrimary" to ColorScheme::inversePrimary,
        "scrim" to ColorScheme::scrim,
    ),
)

internal fun schemeRoles(scheme: ColorScheme): SchemeRoles = schemeGroups.values.flatMap { group ->
    group.map { (name, read) -> name to read(scheme).toRgba() }
}

private val systemScales = listOf("system_accent1", "system_accent2", "system_accent3", "system_neutral1", "system_neutral2")
private val systemSteps = listOf(0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000)
private val keyColors = listOf("primary", "secondary", "tertiary", "neutral", "neutral_variant")

internal fun systemRoleName(role: String, dark: Boolean): String {
    val id = SchemeExport.kebab(role).replace('-', '_')
    return when {
        "Fixed" in role -> "system_$id"
        dark -> "system_${id}_dark"
        else -> "system_${id}_light"
    }
}

internal val systemColorNames = buildSet {
    for (name in systemScales) for (step in systemSteps) add("${name}_$step")
    for (dark in listOf(false, true)) {
        schemeGroups.values.forEach { group -> group.keys.forEach { add(systemRoleName(it, dark)) } }
        keyColors.forEach { add(systemRoleName("palette_key_color_$it", dark)) }
    }
}.toList()

internal fun systemTones(colors: Map<String, Color>): SchemeTones = systemScales.associateWith { name ->
    systemSteps.mapNotNull { step -> colors["${name}_$step"]?.let { step to it } }
}.filterValues { it.isNotEmpty() }

internal fun systemKeyColors(colors: Map<String, Color>, dark: Boolean): SchemeRoles = keyColors.mapNotNull { name ->
    colors[systemRoleName("palette_key_color_$name", dark)]?.let { name to it.toRgba() }
}

internal fun SchemeRoles.withSystemColors(colors: Map<String, Color>, dark: Boolean): SchemeRoles = map { (role, fallback) ->
    role to (colors[systemRoleName(role, dark)]?.toRgba() ?: fallback)
}

internal fun DynamicScheme.tones(): SchemeTones {
    val steps = listOf(100, 99, 98, 96, 95, 94, 92, 90, 87, 80, 70, 60, 50, 40, 35, 30, 25, 24, 22, 20, 17, 12, 10, 6, 5, 4, 0)
    return mapOf(
        "primary" to primaryPalette,
        "secondary" to secondaryPalette,
        "tertiary" to tertiaryPalette,
        "neutral" to neutralPalette,
        "neutralVariant" to neutralVariantPalette,
        "error" to errorPalette,
    ).mapValues { (_, palette) -> steps.map { it to palette.toneColor(it) } }
}

internal fun SchemeTones.asText(): String = entries.joinToString("\n\n") { (name, shades) ->
    shades.joinToString("\n") { (step, color) -> "${name}_$step ${color.toRgba().hex()}" }
}

internal data class MaterialSchemes(val light: SchemeRoles?, val dark: SchemeRoles?) {
    fun archive(tones: SchemeTones): ByteArray {
        val zip = ZipWriter()
        SchemeFormat.entries.forEach { format ->
            SchemeExport.files(format, light, dark).forEach { (name, text) -> zip.add(name, text.encodeToByteArray()) }
        }
        if (tones.isNotEmpty()) zip.add("tones.txt", tones.asText().encodeToByteArray())
        return zip.toByteArray()
    }
}

private val roleHex = Regex("#[0-9a-fA-F]{6}")

internal fun parseMaterialSchemes(text: String): MaterialSchemes? {
    val json = JsonTools.parse(text).getOrNull() as? JsonObject ?: return null
    fun read(theme: String): SchemeRoles? {
        val colors = json[theme] as? JsonObject ?: return null
        return schemeGroups.values.flatMap { group ->
            group.keys.map { name ->
                val hex = (colors[name] as? JsonPrimitive)?.content ?: return null
                if (!roleHex.matches(hex)) return null
                name to ColorMath.fromRgbInt(hex.substring(1).toInt(16))
            }
        }
    }
    val light = if ("light" in json) read("light") ?: return null else null
    val dark = if ("dark" in json) read("dark") ?: return null else null
    if (light == null && dark == null) return null
    return MaterialSchemes(light, dark)
}
