package com.vasmarfas.card.tools.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.materialkolor.Contrast
import com.materialkolor.PaletteStyle
import com.materialkolor.ktx.toDynamicScheme
import com.materialkolor.toColorScheme
import com.vasmarfas.card.core.Prefs
import com.vasmarfas.card.core.openSource
import com.vasmarfas.card.core.platformDynamicColorScheme
import com.vasmarfas.card.core.platformSystemColors
import com.vasmarfas.card.core.saveBytes
import com.vasmarfas.card.core.str
import com.vasmarfas.card.core.supportsDynamicColor
import com.vasmarfas.card.resources.*
import com.vasmarfas.card.tools.Tool
import com.vasmarfas.card.tools.ToolCategory
import com.vasmarfas.card.tools.media.SaveButton
import com.vasmarfas.card.tools.text.OutputCard
import com.vasmarfas.card.ui.components.ChoiceChips
import com.vasmarfas.card.ui.components.DropdownChoice
import com.vasmarfas.card.ui.components.ErrorText
import com.vasmarfas.card.ui.components.Hint
import com.vasmarfas.card.ui.components.LocalOpenTool
import com.vasmarfas.card.ui.components.OpenFileButton
import com.vasmarfas.card.ui.components.SegmentedChoice
import com.vasmarfas.card.ui.components.SwitchRow
import com.vasmarfas.card.ui.components.ToolInputField
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.readString
import org.jetbrains.compose.resources.StringResource

val materialSchemeTool = Tool(
    id = "material-scheme",
    category = ToolCategory.DESIGN,
    title = Res.string.material_3_scheme,
    description = Res.string.material_scheme_description,
    icon = Icons.Filled.Style,
    keywords = listOf(
        "material you", "monet", "scheme", "seed", "tonal", "theme", "dynamic color", "system palette", "wcag",
        "схема", "тема", "материал", "палитра", "системные цвета", "динамические цвета", "оттенки", "контраст",
    ),
) { MaterialSchemeScreen() }

private enum class SchemeSource(val title: StringResource) {
    DEVICE(Res.string.scheme_device),
    COLOR(Res.string.scheme_color),
    JSON(Res.string.json),
}

private enum class SchemeTab(val title: StringResource) {
    ROLES(Res.string.scheme_roles),
    TONES(Res.string.scheme_tones),
    CONTRAST(Res.string.contrast),
    EXPORT(Res.string.export),
}

private const val SEED_KEY = "material.seed"
private const val JSON_LIMIT = 65536
private val seeds = listOf("#6750A4", "#00696D", "#3F51B5", "#B3261E", "#9C4400", "#006E1C")

@Composable
internal fun MaterialSeedButton(color: Rgba) {
    val openTool = LocalOpenTool.current
    TextButton(onClick = {
        Prefs.store.put(SEED_KEY, color.hex())
        openTool("material-scheme")
    }) { Text(Res.string.scheme_from_color.str()) }
}

@Composable
private fun MaterialSchemeScreen() {
    val sources = SchemeSource.entries.filter { it != SchemeSource.DEVICE || supportsDynamicColor() }
    var source by rememberSaveable { mutableStateOf(sources.first()) }
    var input by rememberSaveable { mutableStateOf(seeds.first()) }
    var json by rememberSaveable { mutableStateOf("") }
    var style by rememberSaveable { mutableStateOf(PaletteStyle.TonalSpot) }
    var contrast by rememberSaveable { mutableStateOf(Contrast.Default) }
    var amoled by rememberSaveable { mutableStateOf(false) }
    var darkOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var tab by rememberSaveable { mutableStateOf(SchemeTab.ROLES) }
    var selected by remember { mutableStateOf<Pair<String, Rgba>?>(null) }

    fun useSeed(hex: String) {
        input = hex
        source = SchemeSource.COLOR
        tab = SchemeTab.ROLES
    }

    LaunchedEffect(Unit) {
        val hex = Prefs.store.get(SEED_KEY) ?: return@LaunchedEffect
        Prefs.store.remove(SEED_KEY)
        useSeed(hex)
    }
    SegmentedChoice(
        options = sources,
        selected = source,
        onSelect = {
            source = it
            if (it == SchemeSource.JSON && tab == SchemeTab.TONES) tab = SchemeTab.ROLES
        },
        label = { it.title.str() },
    )
    val schemes: MaterialSchemes
    val tones: SchemeTones
    val preferDark = darkOverride ?: isSystemInDarkTheme()
    val system = platformSystemColors(systemColorNames)
    val lightDevice = platformDynamicColorScheme(false)
    val darkDevice = platformDynamicColorScheme(true)
    val compose = remember(lightDevice, darkDevice) {
        MaterialSchemes(lightDevice?.let(::schemeRoles), darkDevice?.let(::schemeRoles))
    }
    val device = remember(compose, system) {
        MaterialSchemes(compose.light?.withSystemColors(system, false), compose.dark?.withSystemColors(system, true))
    }
    when (source) {
        SchemeSource.DEVICE -> {
            if (device.light == null || device.dark == null) {
                Hint(Res.string.scheme_android.str())
                return
            }
            schemes = device
            tones = remember(system) { systemTones(system) }
            if (systemRoleName("primary", preferDark) !in system) Hint(Res.string.scheme_fallback.str())
        }
        SchemeSource.COLOR -> {
            val seed = remember(input) { ColorMath.parse(input)?.copy(a = 255) }
            ToolInputField(
                value = input,
                onValueChange = { input = it },
                label = Res.string.seed_color.str(),
                placeholder = "#6750A4",
                isError = input.isNotBlank() && seed == null,
                monospace = true,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                seeds.forEach { hex ->
                    val color = ColorMath.parse(hex)!!
                    ColorSwatch(color, hex, Modifier.weight(1f), height = 48.dp, onClick = { input = hex })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownChoice(
                    options = PaletteStyle.entries,
                    selected = style,
                    onSelect = { style = it },
                    label = Res.string.palette_style.str(),
                    text = { it.name },
                    modifier = Modifier.weight(1f),
                )
                DropdownChoice(
                    options = Contrast.entries,
                    selected = contrast,
                    onSelect = { contrast = it },
                    label = Res.string.contrast.str(),
                    text = {
                        when (it) {
                            Contrast.Reduced -> Res.string.scheme_reduced
                            Contrast.Default -> Res.string.scheme_standard
                            Contrast.Medium -> Res.string.scheme_medium
                            Contrast.High -> Res.string.scheme_high
                        }.str()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (seed == null) {
                ErrorText(Res.string.unknown_color_format.str())
                return
            }
            val light = remember(seed, style, contrast) { seed.toColor().toDynamicScheme(false, style, contrast.value) }
            val dark = remember(seed, style, contrast) { seed.toColor().toDynamicScheme(true, style, contrast.value) }
            schemes = remember(light, dark, amoled) {
                MaterialSchemes(schemeRoles(light.toColorScheme()), schemeRoles(dark.toColorScheme(isAmoled = amoled)))
            }
            tones = if (tab == SchemeTab.TONES || tab == SchemeTab.EXPORT) {
                remember(light, dark, preferDark) { (if (preferDark) dark else light).tones() }
            } else {
                emptyMap()
            }
        }
        SchemeSource.JSON -> {
            var readError by remember { mutableStateOf(false) }
            OpenFileButton(setOf("json")) { file ->
                val loaded = withContext(Dispatchers.Default) {
                    runCatching {
                        if (file.size() > JSON_LIMIT) return@runCatching null
                        file.openSource().buffered().use { stream ->
                            if (stream.request(JSON_LIMIT + 1L)) null else stream.readString().removePrefix("\uFEFF")
                        }
                    }.getOrNull()
                }
                readError = loaded == null
                json = loaded.orEmpty()
            }
            ToolInputField(
                value = json,
                onValueChange = {
                    readError = it.length > JSON_LIMIT || it.encodeToByteArray().size > JSON_LIMIT
                    json = if (readError) "" else it
                },
                label = "colors.json",
                singleLine = false,
                maxLines = 4,
                monospace = true,
            )
            val parsed = remember(json) { parseMaterialSchemes(json) }
            if (parsed == null) {
                when {
                    readError -> ErrorText(Res.string.scheme_read_error.str())
                    json.isBlank() -> Hint(Res.string.scheme_import_hint.str())
                    else -> ErrorText(Res.string.scheme_invalid.str())
                }
                return
            }
            schemes = parsed
            tones = emptyMap()
        }
    }

    val dark = schemes.light == null || (preferDark && schemes.dark != null)
    val roles = if (dark) schemes.dark!! else schemes.light
    val both = schemes.light != null && schemes.dark != null
    if (both) {
        SegmentedChoice(
            options = listOf(false, true),
            selected = dark,
            onSelect = { darkOverride = it },
            label = { if (it) Res.string.dark.str() else Res.string.light.str() },
        )
    } else {
        Hint(if (dark) Res.string.dark.str() else Res.string.light.str())
    }
    if (source == SchemeSource.COLOR && (dark || amoled)) {
        SwitchRow(Res.string.scheme_amoled.str(), amoled, { amoled = it })
    }
    val inspect: (String, Rgba) -> Unit = { name, color -> selected = name to color }
    SchemePreview(roles, inspect)
    val sections = SchemeTab.entries.filter { it != SchemeTab.TONES || source == SchemeSource.COLOR || tones.isNotEmpty() }
    val activeTab = if (tab in sections) tab else SchemeTab.ROLES
    SegmentedChoice(
        options = sections,
        selected = activeTab,
        onSelect = { tab = it },
        label = { it.title.str() },
    )
    when (activeTab) {
        SchemeTab.ROLES -> {
            val isDevice = source == SchemeSource.DEVICE
            val reference = if (isDevice) compose else device
            val compare = if (dark) reference.dark else reference.light
            SchemeSwatches(schemes, dark, compare, isDevice, inspect)
        }
        SchemeTab.TONES -> {
            val keys = if (source == SchemeSource.DEVICE) systemKeyColors(system, dark) else emptyList()
            SchemeToneGrid(tones, keys, dark, inspect)
        }
        SchemeTab.CONTRAST -> SchemeContrast(roles)
        SchemeTab.EXPORT -> SchemeFiles(schemes, tones, dark)
    }
    selected?.let { (name, color) ->
        SchemeColorDialog(name, color, onSeed = { useSeed(color.hex()) }, onDismiss = { selected = null })
    }
}

@Composable
private fun SchemeFiles(schemes: MaterialSchemes, tones: SchemeTones, dark: Boolean) {
    var format by rememberSaveable { mutableStateOf(SchemeFormat.Kotlin) }
    var both by rememberSaveable { mutableStateOf(true) }
    if (schemes.light != null && schemes.dark != null) {
        SwitchRow(Res.string.scheme_both.str(), both, { both = it })
    }
    val export = MaterialSchemes(schemes.light.takeIf { both || !dark }, schemes.dark.takeIf { both || dark })
    key(export, tones) {
        SaveButton(Res.string.scheme_zip.str()) {
            val bytes = withContext(Dispatchers.Default) { export.archive(tones) }
            saveBytes(bytes, "material-3.zip")
        }
    }
    ChoiceChips(
        options = SchemeFormat.entries,
        selected = format,
        onSelect = { format = it },
        label = { if (it == SchemeFormat.Kotlin) it.name else it.name.uppercase() },
    )
    val files = remember(format, export) { SchemeExport.files(format, export.light, export.dark) }
    files.forEach { (name, text) ->
        key(name, text) {
            SaveButton("${Res.string.save_file.str()}  $name") {
                saveBytes(text.encodeToByteArray(), name.replace('/', '-'))
            }
        }
        OutputCard(text, name)
    }
}
