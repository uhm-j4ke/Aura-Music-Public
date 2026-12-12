package dev.aura.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.aura.music.MainViewModel
import dev.aura.music.provider.BUNDLED_MORI_REVISION
import dev.aura.music.provider.MoriUpdateChecker
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

@Composable
internal fun PlaybackEngineSettings(experimentalFirst: Boolean, powerSave: Boolean, onChange: (Boolean) -> Unit) {
    val motion = LocalInterfaceMotion.current && LocalNavigationActive.current && !powerSave
    val spec = LocalMotionStyle.current.spec(tween<Float>(520, easing = SmoothMotionEasing))
    val phase = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(experimentalFirst) }
    LaunchedEffect(experimentalFirst, motion) {
        val changed = previous != experimentalFirst
        previous = experimentalFirst
        if (changed && motion) {
            phase.snapTo(0f)
            phase.animateTo(1f, spec)
        } else phase.snapTo(1f)
    }
    val scheme = MaterialTheme.colorScheme
    SettingsPanel {
        Text("Streaming engine", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        SettingToggle("Experimental engine first", experimentalFirst,
            summary = "Change the order for new YouTube tracks.", onChange = onChange)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val step = phase.value.coerceIn(0f, 1f)
                    val radius = size.minDimension / 2f
                    if (motion) repeat(3) { ring ->
                        val wave = ((step - ring * .12f) / .76f).coerceIn(0f, 1f)
                        if (wave > 0f && wave < 1f) drawCircle(
                            scheme.primary.copy(alpha = (1f - wave) * .45f), radius * (.35f + .63f * wave),
                            style = Stroke(1.5.dp.toPx()),
                        )
                    }
                    drawCircle(scheme.primaryContainer, radius * .46f)
                }
                Icon(Icons.Rounded.GraphicEq, null, Modifier.size(19.dp), tint = scheme.onPrimaryContainer)
            }
            Column {
                Text(if (experimentalFirst) "Primary · Experimental" else "Primary · ArchiveTune",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(if (experimentalFirst) "Backup · ArchiveTune" else "Backup · Experimental",
                    style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = .74f))
            }
        }
    }
}

private const val MORI_CHECKED = "moriUpdateCheckTime"
private const val MORI_DISCOVERED = "moriUpstreamRevision"
private const val MORI_DISMISSED = "moriDismissedRevision"

@Composable
internal fun MoriUpdateSettings(vm: MainViewModel, preferences: Map<String, String>, powerSave: Boolean) {
    val active = LocalNavigationActive.current
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var dismissed by rememberSaveable { mutableStateOf<String?>(null) }
    val revision = preferences[MORI_DISCOVERED]?.takeIf { it != BUNDLED_MORI_REVISION }
    val check: (Boolean) -> Unit = { manual ->
        if (!checking) {
            checking = true
            vm.task {
                val now = System.currentTimeMillis().toString()
                try {
                    val latest = MoriUpdateChecker.latestRevision()
                    vm.graph.preferences.setAll(mapOf(MORI_CHECKED to now, MORI_DISCOVERED to latest))
                    if (manual) status = if (latest == BUNDLED_MORI_REVISION) "Mori is up to date." else "A newer Mori revision is available."
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    vm.graph.preferences.set(MORI_CHECKED, now)
                    if (manual) status = "Couldn’t check for updates. Try again later."
                } finally {
                    checking = false
                }
            }
        }
    }
    LaunchedEffect(active, powerSave) {
        if (!active || powerSave) return@LaunchedEffect
        val last = vm.graph.preferences.get(MORI_CHECKED).toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - last !in 0 until TimeUnit.DAYS.toMillis(1)) check(false)
    }
    SettingsPanel {
        Text("Mori updates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (status != null) Text(status.orEmpty(), style = MaterialTheme.typography.bodyMedium)
        BrowseButton(if (checking) "Checking Mori updates…" else "Check for Mori updates", { check(true) },
            style = BrowseButtonStyle.Tonal)
    }
    if (active && revision != null && revision != dismissed && revision != preferences[MORI_DISMISSED]) {
        val dismiss = {
            dismissed = revision
            vm.set(MORI_DISMISSED, revision)
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("New version of Mori detected") },
            text = { Text("Mori ${revision.take(8)} is available upstream. It needs to be included in a signed Aura update before you can install it.") },
            confirmButton = { TextButton(onClick = dismiss) { Text("OK") } },
        )
    }
}
