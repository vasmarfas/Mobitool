package com.vasmarfas.card.tools.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.vasmarfas.card.core.Prefs
import com.vasmarfas.card.core.str
import com.vasmarfas.card.resources.*
import com.vasmarfas.card.ui.components.ActionButton
import com.vasmarfas.card.ui.components.DropdownChoice
import com.vasmarfas.card.ui.components.Hint
import com.vasmarfas.card.ui.components.KeyValueRow
import com.vasmarfas.card.ui.components.LocalOpenTool
import com.vasmarfas.card.ui.components.ResultCard
import com.vasmarfas.card.ui.components.SegmentedChoice
import com.vasmarfas.card.ui.components.SwitchRow
import com.vasmarfas.card.ui.components.ToolInputField
import com.vasmarfas.card.ui.components.rememberCopy

@Composable
internal fun SchemePreview(roles: SchemeRoles, inspect: (String, Rgba) -> Unit) {
    val colors = remember(roles) { roles.toMap() }
    val copy = rememberCopy()
    val surface = colors.getValue("surfaceContainer")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(surface.toColor()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("surfaceContainer", Modifier.weight(1f), color = colors.getValue("onSurface").toColor(), style = MaterialTheme.typography.labelLarge)
            Text(surface.hex(), color = colors.getValue("onSurfaceVariant").toColor(), style = MaterialTheme.typography.labelMedium)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Primary", "Secondary", "Tertiary").forEach { label ->
                val name = label.lowercase()
                val color = colors.getValue(name)
                ColorSwatch(
                    color, label, Modifier.weight(1f), color.hex(),
                    onClick = { copy(color.hex()) },
                    onLongClick = { inspect(name, color) },
                    textColor = colors.getValue("on$label").toColor(),
                )
            }
        }
    }
}

private enum class Compare { NONE, THEMES, REFERENCE }

@Composable
internal fun SchemeSwatches(
    schemes: MaterialSchemes,
    dark: Boolean,
    reference: SchemeRoles?,
    isDevice: Boolean,
    inspect: (String, Rgba) -> Unit,
) {
    val options = buildList {
        add(Compare.NONE)
        if (schemes.light != null && schemes.dark != null) add(Compare.THEMES)
        if (reference != null) add(Compare.REFERENCE)
    }
    var mode by rememberSaveable(options) { mutableStateOf(Compare.NONE) }
    var changesOnly by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    if (options.size > 1) {
        SegmentedChoice(
            options = options,
            selected = mode,
            onSelect = { mode = it },
            label = {
                when (it) {
                    Compare.NONE -> Res.string.scheme_single.str()
                    Compare.THEMES -> Res.string.scheme_themes.str()
                    Compare.REFERENCE -> if (isDevice) "Compose" else Res.string.scheme_vs_device.str()
                }
            },
        )
    }
    val active = if (dark) schemes.dark!! else schemes.light!!
    val left = remember(schemes, active, mode) { (if (mode == Compare.THEMES) schemes.light!! else active).toMap() }
    val right = remember(schemes, reference, mode) {
        when (mode) {
            Compare.NONE -> null
            Compare.THEMES -> schemes.dark?.toMap()
            Compare.REFERENCE -> reference?.toMap()
        }
    }
    if (right != null) {
        val changed = left.count { (name, value) -> right[name] != value }
        SwitchRow(
            label = Res.string.scheme_changes.str(),
            checked = changesOnly,
            onCheckedChange = { changesOnly = it },
            description = "${Res.string.differences.str()}  $changed/${left.size}",
        )
    }
    ToolInputField(filter, { filter = it }, Res.string.scheme_find.str(), placeholder = "primary, #6750A4")
    Hint(Res.string.scheme_tap.str())
    val copy = rememberCopy()
    val query = filter.trim()
    val groups = remember(left, right, query, changesOnly) {
        schemeGroups.mapValues { (_, group) ->
            group.keys.filter { name ->
                val a = left.getValue(name)
                val b = right?.getValue(name)
                (b == null || !changesOnly || a != b) &&
                    (name.contains(query, true) || a.hex().contains(query, true) || b?.hex()?.contains(query, true) == true)
            }
        }.filterValues { it.isNotEmpty() }
    }
    if (groups.isEmpty()) Hint(if (query.isEmpty()) Res.string.match.str() else Res.string.no_results.str())
    groups.forEach { (title, names) ->
        ResultCard(title.str()) {
            if (right == null) {
                names.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { name ->
                            val color = left.getValue(name)
                            ColorSwatch(
                                color, name, Modifier.weight(1f), color.hex(),
                                onClick = { copy(color.hex()) },
                                onLongClick = { inspect(name, color) },
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = when {
                        mode == Compare.THEMES -> Res.string.light.str() to Res.string.dark.str()
                        isDevice -> Res.string.device.str() to "Compose"
                        else -> Res.string.scheme_selected.str() to Res.string.device.str()
                    }
                    Text(labels.first, Modifier.weight(1f))
                    Text(labels.second, Modifier.weight(1f))
                }
                names.forEach { name ->
                    Text(name, style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (color in listOf(left.getValue(name), right.getValue(name))) {
                            ColorSwatch(
                                color, color.hex(), Modifier.weight(1f), height = 48.dp,
                                onClick = { copy(color.hex()) },
                                onLongClick = { inspect(name, color) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SchemeToneGrid(tones: SchemeTones, keys: SchemeRoles, dark: Boolean, inspect: (String, Rgba) -> Unit) {
    val copy = rememberCopy()
    val names = tones.keys.toList()
    val device = names.first().startsWith("system_")
    var name by rememberSaveable(device) { mutableStateOf(names.first()) }
    if (keys.isNotEmpty()) {
        ResultCard(Res.string.scheme_keys.str()) {
            keys.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (key, color) ->
                        ColorSwatch(
                            color, key, Modifier.weight(1f), color.hex(),
                            onClick = { copy(color.hex()) },
                            onLongClick = { inspect(systemRoleName("palette_key_color_$key", dark), color) },
                        )
                    }
                }
            }
        }
    }
    DropdownChoice(
        options = names,
        selected = name,
        onSelect = { name = it },
        label = Res.string.tonal_ramp.str(),
        text = { it },
    )
    Hint(if (device) Res.string.scheme_android_tones.str() else Res.string.scheme_hct.str())
    Hint(Res.string.scheme_tap.str())
    val shades = tones.getValue(name)
    ResultCard {
        Row(Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(8.dp))) {
            shades.forEach { (_, color) -> Spacer(Modifier.weight(1f).height(28.dp).background(color)) }
        }
        shades.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (step, tone) ->
                    val color = tone.toRgba()
                    ColorSwatch(
                        color, step.toString(), Modifier.weight(1f), color.hex(),
                        onClick = { copy(color.hex()) },
                        onLongClick = { inspect("${name}_$step", color) },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    ActionButton(Res.string.scheme_copy_tones.str(), { copy(tones.asText()) })
}

@Composable
internal fun SchemeColorDialog(name: String, color: Rgba, onSeed: () -> Unit, onDismiss: () -> Unit) {
    val openTool = LocalOpenTool.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WideSwatch(color, color.hex())
                KeyValueRow("HEX", color.hex())
                KeyValueRow("RGB", ColorMath.rgbString(color))
                KeyValueRow("HSL", ColorMath.hslString(color))
                KeyValueRow("Compose", color.composeLiteral)
                if (name.startsWith("system_")) {
                    KeyValueRow("XML", "@android:color/$name")
                } else if ('_' !in name) {
                    KeyValueRow("CSS", "var(--md-sys-color-${SchemeExport.kebab(name)})")
                }
                TextButton(onClick = {
                    onDismiss()
                    Prefs.store.put(COLOR_HANDOFF_KEY, color.hex())
                    openTool("color-converter")
                }) { Text(Res.string.open_in_color_tool.str()) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onSeed()
            }) { Text(Res.string.scheme_seed.str()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Res.string.done.str()) } },
    )
}
