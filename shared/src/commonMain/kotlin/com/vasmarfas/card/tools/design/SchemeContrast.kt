package com.vasmarfas.card.tools.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vasmarfas.card.core.fmt
import com.vasmarfas.card.core.str
import com.vasmarfas.card.resources.*
import com.vasmarfas.card.ui.components.ActionButton
import com.vasmarfas.card.ui.components.DropdownChoice
import com.vasmarfas.card.ui.components.Hint
import com.vasmarfas.card.ui.components.ResultCard
import com.vasmarfas.card.ui.components.SwitchRow
import com.vasmarfas.card.ui.components.rememberCopy
import com.vasmarfas.card.ui.theme.LocalStatusColors

internal class SchemePair(val text: String, val background: String, colors: Map<String, Rgba>) {
    val fg = colors.getValue(text)
    val bg = colors.getValue(background)
    val check = Wcag.check(fg, bg)
    val ratio = ((check.ratio * 100).toInt() / 100.0).fmt(2, 2) + ":1"

    fun grade(fail: String) = when {
        check.aaaNormal -> "AAA"
        check.aaNormal -> "AA"
        else -> "AA $fail"
    }

    fun report(fail: String) = "$text ${fg.hex()} / $background ${bg.hex()}  $ratio  ${grade(fail)}"
}

internal fun schemeContrastPairs(colors: Map<String, Rgba>): List<SchemePair> = buildList<SchemePair> {
    fun pair(text: String, background: String) {
        add(SchemePair(text, background, colors))
    }
    for (name in listOf("primary", "secondary", "tertiary", "error")) {
        val on = "on" + name.replaceFirstChar { it.uppercaseChar() }
        pair(on, name)
        pair("${on}Container", "${name}Container")
        pair(name, "surface")
        if (name != "error") {
            for (base in listOf("${name}Fixed", "${name}FixedDim")) {
                pair("${on}Fixed", base)
                pair("${on}FixedVariant", base)
            }
        }
    }
    pair("inverseOnSurface", "inverseSurface")
    pair("inversePrimary", "inverseSurface")
    pair("onBackground", "background")
    pair("onSurfaceVariant", "surfaceVariant")
    for (base in colors.keys) {
        if (base == "surface" || base == "surfaceBright" || base == "surfaceDim" || base.startsWith("surfaceContainer")) {
            pair("onSurface", base)
            pair("onSurfaceVariant", base)
        }
    }
}.sortedBy { it.check.ratio }

@Composable
internal fun SchemeContrast(roles: SchemeRoles) {
    val colors = remember(roles) { roles.toMap() }
    val names = remember(colors) { colors.keys.toList() }
    val pairs = remember(colors) { schemeContrastPairs(colors) }
    var failedOnly by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("onPrimary") }
    var background by rememberSaveable { mutableStateOf("primary") }
    val custom = remember(text, background, colors) { SchemePair(text, background, colors) }
    val copy = rememberCopy()
    val title = Res.string.scheme_wcag_text.str()
    val limits = Res.string.scheme_wcag_limits.str()
    val fail = Res.string.fail.str()
    val customTitle = Res.string.scheme_custom_pair.str()
    val aa = pairs.count { it.check.aaNormal }
    val aaa = pairs.count { it.check.aaaNormal }
    val summary = "AA  $aa/${pairs.size}     AAA  $aaa/${pairs.size}"
    ResultCard(title) {
        Hint(limits)
        Text(summary, style = MaterialTheme.typography.titleMedium)
        ActionButton(
            text = Res.string.scheme_copy_report.str(),
            icon = Icons.Filled.ContentCopy,
            onClick = {
                copy(buildString {
                    appendLine(title)
                    appendLine(limits)
                    appendLine(summary)
                    pairs.forEach { appendLine(it.report(fail)) }
                    appendLine(customTitle)
                    append(custom.report(fail))
                })
            },
        )
    }
    ResultCard(customTitle) {
        DropdownChoice(
            options = names,
            selected = text,
            onSelect = { text = it },
            label = "${Res.string.text.str()} ${custom.fg.hex()}",
            text = { it },
            menuText = { "$it ${colors.getValue(it).hex()}" },
            searchable = true,
        )
        DropdownChoice(
            options = names,
            selected = background,
            onSelect = { background = it },
            label = "${Res.string.background.str()} ${custom.bg.hex()}",
            text = { it },
            menuText = { "$it ${colors.getValue(it).hex()}" },
            searchable = true,
        )
        ContrastRow(custom, fail)
        if (!custom.check.aaNormal) {
            val fixed = remember(custom) { Wcag.nearestPassing(custom.fg, custom.bg, 4.5) }
            if (fixed != null) {
                Hint(Res.string.nearest_passing_text_color.str())
                WideSwatch(fixed, fixed.hex(), "${Wcag.ratio(fixed, custom.bg).fmt(2)}:1") { copy(fixed.hex()) }
            }
        }
    }
    ResultCard {
        SwitchRow(Res.string.scheme_aa_failed.str(), failedOnly, { failedOnly = it })
        if (failedOnly && aa == pairs.size) Hint(Res.string.scheme_aa_passed.str())
        pairs.forEach { pair ->
            if (!failedOnly || !pair.check.aaNormal) ContrastRow(pair, fail)
        }
    }
}

@Composable
private fun ContrastRow(pair: SchemePair, fail: String) {
    val status = LocalStatusColors.current
    val typography = MaterialTheme.typography
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            Res.string.text.str(),
            modifier = Modifier.background(pair.bg.toColor(), RoundedCornerShape(8.dp)).padding(8.dp),
            color = pair.fg.toColor(),
            style = typography.bodyMedium,
        )
        Column(Modifier.weight(1f)) {
            Text(pair.text, style = typography.labelMedium)
            Text(pair.background, style = typography.labelMedium)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(pair.ratio, style = typography.labelLarge)
            Text(
                pair.grade(fail),
                style = typography.labelSmall,
                color = if (pair.check.aaNormal) status.good else status.bad,
            )
        }
    }
}
