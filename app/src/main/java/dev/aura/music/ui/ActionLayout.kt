package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Measure the actual label before shrinking it inside a shared row. */
@Composable
internal fun ActionLabel(label: String, fontWeight: FontWeight? = null) {
    val base = LocalTextStyle.current.merge(TextStyle(fontWeight = fontWeight))
    val measure = rememberTextMeasurer()
    BoxWithConstraints {
        val width = constraints.maxWidth
        val full = measure.measure(label, style = base, softWrap = false, maxLines = 1).size.width
        val original = if (base.fontSize.isSp) base.fontSize.value else 14f
        val minimum = minOf(original, 11f)
        val fit = buttonLabelSize(original, minimum, width, full)
        val allowWrap = full.toDouble() * (fit / original) > width
        Text(label, style = base, fontSize = fit.sp, softWrap = allowWrap, maxLines = if (allowWrap) Int.MAX_VALUE else 1)
    }
}

internal fun buttonLabelSize(original: Float, minimum: Float, width: Int, measured: Int): Float =
    if (width >= measured || measured <= 0) original
    else (original * ((width - 2).coerceAtLeast(0).toFloat() / measured)).coerceAtLeast(minimum)

/** One labelled selector when showing every option would crowd the row. */
@Composable
internal fun ActionSelector(label: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().pulseSectionButton()
            .semantics { contentDescription = "$label, $selected" },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { ActionLabel(selected) }
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp))
        }
        AuraPopup(expanded, { expanded = false }) {
            options.forEach { choice ->
                AuraMenuItem(text = { Text(choice) }, onClick = { expanded = false; onSelect(choice) },
                    trailingIcon = if (choice == selected) { { Icon(Icons.Rounded.Check, "Selected") } } else null)
            }
        }
    }
}

@Composable
internal fun ChoiceRow(
    count: Int, modifier: Modifier = Modifier, content: @Composable RowScope.(compact: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val compact = maxWidth < (count * 110).dp || LocalDensity.current.fontScale > 1.2f
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically) { content(compact) }
    }
}


@Composable
internal fun ChoiceStrip(
    label: String, options: List<String>, selected: String, onSelect: (String) -> Unit,
    displayLabel: (String) -> String = { it },
) {
    val measure = rememberTextMeasurer()
    val textStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    val pulse = LocalPulseInterface.current
    val spotify = LocalSpotifyStyle.current
    val neutral = LocalNeutralSettingsControls.current
    val ember = LocalEmberInterface.current
    val ink = LocalContentColor.current
    val scheme = MaterialTheme.colorScheme
    val accent = when {
        neutral -> scheme.secondaryContainer
        pulse -> PulseViolet
        spotify -> spotifyAccent()
        else -> scheme.primary
    }
    val selectedInk = when {
        neutral -> scheme.onSecondaryContainer
        ember -> scheme.onPrimary
        accent.luminance() > .45f -> Color.Black
        else -> Color.White
    }
    val shape = when {
        pulse -> RoundedCornerShape(19.dp)
        spotify || ember -> CircleShape
        else -> RoundedCornerShape(11.dp)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 5.dp
        val widths = with(LocalDensity.current) {
            options.map { choice ->
                val text = measure.measure(displayLabel(choice), style = textStyle, softWrap = false, maxLines = 1)
                (text.size.width.toDp() + 17.dp).coerceAtLeast(48.dp)
            }
        }
        val required = widths.fold(0.dp) { total, width -> total + width } + gap * (options.size - 1)
        if (required > maxWidth) {
            ActionSelector(label, selected, options, onSelect)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                options.forEachIndexed { index, choice ->
                    val isSelected = selected == choice
                    val caption = displayLabel(choice)
                    Box(
                        Modifier.weight(widths[index].value).heightIn(min = 48.dp).pulseSectionButton(index).clip(shape)
                            .selectable(isSelected, role = Role.Tab, onClick = { onSelect(choice) })
                            .background(if (isSelected) accent else ink.copy(alpha = .075f))
                            .then(if (caption != choice) Modifier.semantics { contentDescription = choice } else Modifier)
                            .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(caption, style = textStyle, color = if (isSelected) selectedInk else ink,
                            softWrap = false, maxLines = 1)
                    }
                }
            }
        }
    }
}
