package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.*

internal const val SAVED_COLOURS = "savedColours"
internal const val PALETTE_LIMIT = 32

internal fun savedColours(raw: String?) = raw.orEmpty().split(',').filter {
    it.length == 6 && parseColour(it) != null
}.map { it.uppercase() }.distinct().take(PALETTE_LIMIT)

internal data class WheelColour(val hue: Float, val saturation: Float, val brightness: Float) {
    fun hex() = (Color.hsv(hue, saturation, brightness).toArgb() and 0xFFFFFF)
        .toString(16).padStart(6, '0').uppercase()

    fun at(x: Float, y: Float): WheelColour {
        val distance = hypot(x, y)
        val angle = if (distance < .001f) hue else (atan2(y, x) * 180f / PI.toFloat() + 360f) % 360f
        // A black starting colour would otherwise hide every hue.
        return WheelColour(angle, distance.coerceAtMost(1f), if (brightness == 0f) 1f else brightness)
    }
}

internal fun Color.toWheel(previousHue: Float = 0f): WheelColour {
    val high = maxOf(red, green, blue)
    val delta = high - minOf(red, green, blue)
    if (delta == 0f) return WheelColour(previousHue, 0f, high)
    val sector = when (high) {
        red -> (green - blue) / delta
        green -> (blue - red) / delta + 2f
        else -> (red - green) / delta + 4f
    }
    return WheelColour((sector * 60 + 360f) % 360f, delta / high, high)
}

@Composable
internal fun ColourEditor(title: String, initial: String?, saved: List<String>,
    savePalette: (List<String>) -> Unit, apply: (String) -> Unit, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(26.dp)
        val fill = MaterialTheme.colorScheme.surface
        Surface(Modifier.padding(12.dp).widthIn(max = 416.dp).fillMaxWidth().imePadding()
            .liquidMenu(shape, 26.dp, fill, MaterialTheme.colorScheme.onSurface),
            shape = shape, tonalElevation = 4.dp,
            color = if (LocalGlassWindow.current == null) fill else Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface) {
            ColourControls(title, initial, saved, savePalette, apply, close)
        }
    }
}

@Composable
internal fun ColourControls(title: String, initial: String?, saved: List<String>,
    savePalette: (List<String>) -> Unit, apply: (String) -> Unit, close: () -> Unit) {
    val start = remember { (parseColour(initial) ?: Color(0xFF846BDA)).toWheel() }
    var hex by rememberSaveable { mutableStateOf(start.hex()) }
    var hue by rememberSaveable { mutableFloatStateOf(start.hue) }
    var saturation by rememberSaveable { mutableFloatStateOf(start.saturation) }
    var brightness by rememberSaveable { mutableFloatStateOf(start.brightness) }
    val wheel = WheelColour(hue, saturation, brightness)
    fun choose(next: WheelColour, text: String = next.hex()) {
        hue = next.hue
        saturation = next.saturation
        brightness = next.brightness
        hex = text
    }
    fun type(value: String) {
        hex = value.trim().removePrefix("#").take(6).uppercase()
        parseColour(hex)?.let { choose(it.toWheel(hue), hex) }
    }
    val valid = parseColour(hex) != null
    val colour = Color.hsv(hue, saturation, brightness)
    val favourite = hex in saved
    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(close) { Icon(Icons.Rounded.Close, "Cancel") }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            ColourWheel(wheel) { choose(it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.BrightnessLow, null, Modifier.size(18.dp))
                Slider(brightness, { choose(wheel.copy(brightness = it)) },
                    Modifier.weight(1f).semantics { contentDescription = "Brightness" })
                Icon(Icons.Rounded.BrightnessHigh, null, Modifier.size(21.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(44.dp).background(colour, CircleShape)
                    .border(1.dp, LocalContentColor.current.copy(.35f), CircleShape))
                OutlinedTextField(hex, ::type, Modifier.weight(1f), label = { Text("Hex") },
                    prefix = { Text("#") }, singleLine = true, isError = !valid,
                    textStyle = MaterialTheme.typography.bodyMedium)
                IconToggleButton(favourite, { add ->
                    savePalette(if (add) listOf(hex) + saved else saved - hex)
                }, enabled = valid && (favourite || saved.size < PALETTE_LIMIT)) {
                    Icon(if (favourite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (favourite) "Remove saved colour" else "Save colour")
                }
            }
            if (saved.size == PALETTE_LIMIT && !favourite)
                Text("Remove a saved colour to make room.", style = MaterialTheme.typography.bodySmall)
            if (saved.isNotEmpty()) ColourStrip("Saved colours", saved, hex, ::type)
            ColourStrip("Swatches", swatches, hex, ::type)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            TextButton({ apply("") }) { Text("Reset") }
            Button({ apply(hex) }, enabled = valid) { Text("Apply") }
        }
    }
}

@Composable
private fun ColourStrip(title: String, values: List<String>, current: String, choose: (String) -> Unit) {
    Text(title, Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        for (value in values) {
            val tone = requireNotNull(parseColour(value))
            IconButton({ choose(value) }, Modifier.semantics { selected = value == current }) {
                Box(Modifier.size(35.dp).background(tone, CircleShape)
                    .border(1.dp, LocalContentColor.current.copy(.25f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (value == current) Icons.Rounded.Check else Icons.Rounded.Circle, "#$value",
                        tint = if (value == current) tone.readableInk() else Color.Transparent)
                }
            }
        }
    }
}

@Composable
private fun ColourWheel(wheel: WheelColour, change: (WheelColour) -> Unit) {
    val current by rememberUpdatedState(wheel)
    val choose by rememberUpdatedState(change)
    val spectrum = remember { Brush.sweepGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }) }
    Canvas(Modifier.size(206.dp).semantics {
        contentDescription = "Hue and saturation"
        stateDescription = "${wheel.hue.roundToInt()} degrees, ${(wheel.saturation * 100).roundToInt()} percent"
        customActions = listOf(
            CustomAccessibilityAction("Next hue") { choose(wheel.copy(hue = (wheel.hue + 10f) % 360f)); true },
            CustomAccessibilityAction("Previous hue") { choose(wheel.copy(hue = (wheel.hue + 350f) % 360f)); true },
            CustomAccessibilityAction("More saturation") { choose(wheel.copy(saturation = min(1f, wheel.saturation + .05f))); true },
            CustomAccessibilityAction("Less saturation") { choose(wheel.copy(saturation = max(0f, wheel.saturation - .05f))); true },
        )
    }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val middle = Offset(size.width / 2f, size.height / 2f)
            val radius = (min(size.width, size.height) / 2f - 10.dp.toPx()).coerceAtLeast(1f)
            if ((down.position - middle).getDistance() > radius + 10.dp.toPx()) return@awaitEachGesture
            fun pick(point: Offset) {
                val delta = (point - middle) / radius
                choose(current.at(delta.x, delta.y))
            }
            down.consume()
            pick(down.position)
            while (true) {
                val touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!touch.pressed) break
                touch.consume()
                pick(touch.position)
            }
        }
    }) {
        val radius = (size.minDimension / 2f - 10.dp.toPx()).coerceAtLeast(1f)
        drawCircle(spectrum, radius)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), radius = radius), radius)
        drawCircle(Color.Black.copy(alpha = 1f - wheel.brightness), radius)
        val angle = wheel.hue * PI.toFloat() / 180f
        val point = center + Offset(cos(angle), sin(angle)) * (radius * wheel.saturation)
        drawCircle(Color.Black, 9.dp.toPx(), point, style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, 8.dp.toPx(), point, style = Stroke(2.dp.toPx()))
    }
}
