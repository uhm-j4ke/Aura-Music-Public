package dev.aura.music.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.aura.music.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Android keeps enabled aliases across upgrades. Keep their original component names
// even when the artwork and the names shown in Settings change.
internal enum class LauncherIcon(
    private val alias: String,
    @DrawableRes val background: Int,
    @DrawableRes val foreground: Int,
) {
    Halo("LauncherOriginal", R.drawable.ic_aura_halo_back, R.drawable.ic_aura_halo_front),
    Orbit("LauncherClassic", R.drawable.ic_aura_orbit_back, R.drawable.ic_aura_orbit_front),
    Crest("LauncherPulse", R.drawable.ic_aura_crest_back, R.drawable.ic_aura_crest_front),
    Ember("LauncherAfterglow", R.drawable.ic_aura_ember_back, R.drawable.ic_aura_ember_front);

    fun component(packageName: String) = ComponentName(packageName, "$packageName.$alias")
}

internal fun activeLauncherIcon(context: Context): LauncherIcon = LauncherIcon.entries.firstOrNull { icon ->
    when (context.packageManager.getComponentEnabledSetting(icon.component(context.packageName))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == LauncherIcon.Halo
        else -> false
    }
} ?: LauncherIcon.Halo

@Synchronized
internal fun setLauncherIcon(context: Context, selected: LauncherIcon) {
    val manager = context.packageManager
    val active = selected.component(context.packageName)
    val components = LauncherIcon.entries.map { it.component(context.packageName) }
    val states = components.associateWith(manager::getComponentEnabledSetting)
    val target = components.associateWith {
        if (it == active) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }
    val changes = target.filter { (component, state) -> states[component] != state }
    if (changes.isEmpty()) return
    val flags = PackageManager.DONT_KILL_APP
    if (Build.VERSION.SDK_INT >= 33) {
        manager.setComponentEnabledSettings(changes.map { (component, state) ->
            PackageManager.ComponentEnabledSetting(component, state, flags)
        })
    } else {
        // Keep one launcher entry available even between the individual updates.
        val order = listOf(active) + components.filter { it != active }
        val applied = mutableListOf<ComponentName>()
        try {
            order.forEach { component ->
                changes[component]?.let { state ->
                    manager.setComponentEnabledSetting(component, state, flags)
                    applied += component
                }
            }
        } catch (error: Exception) {
            applied.asReversed().forEach { component ->
                runCatching { manager.setComponentEnabledSetting(component, states.getValue(component), flags) }
            }
            throw error
        }
    }
}

@Composable
internal fun LauncherIconSettings() {
    val context = LocalContext.current.applicationContext
    var selected by remember(context) { mutableStateOf(activeLauncherIcon(context)) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Text("Your launcher may take a moment to refresh.",
        style = MaterialTheme.typography.bodyMedium, color = Muted)
    LauncherIconChoices(selected, enabled = !busy) { icon ->
        if (busy || icon == selected) return@LauncherIconChoices
        busy = true
        failed = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) { setLauncherIcon(context, icon) }
                selected = icon
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                selected = activeLauncherIcon(context)
                failed = true
            } finally {
                busy = false
            }
        }
    }
    if (failed) Text("Couldn't update the launcher icon.", color = MaterialTheme.colorScheme.error)
}

// Android masks the central 72dp of a 108dp adaptive icon. Compose draws the original
// bitmap, so reproduce the launcher layer's inset without shrinking its background.
internal const val LAUNCHER_PREVIEW_SCALE = (108f / 72f) * .82f

@Composable
internal fun LauncherIconChoices(selected: LauncherIcon, enabled: Boolean = true, onSelect: (LauncherIcon) -> Unit) {
    val markSize = 54.dp * LAUNCHER_PREVIEW_SCALE
    val icons = LauncherIcon.entries
    val choices: @Composable (List<LauncherIcon>) -> Unit = { group ->
        SettingsGroup {
            group.forEach { icon ->
                val checked = selected == icon
                val scheme = MaterialTheme.colorScheme
                val fill = if (checked) scheme.primary else scheme.surfaceContainer
                val ink = fill.readableInk()
                Row(Modifier.settingsRow().fillMaxWidth().clip(RoundedCornerShape(if (checked) 26.dp else 6.dp))
                    .background(fill).selectable(checked, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(icon) })
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(54.dp).clip(RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                        Image(painterResource(icon.background), null, Modifier.matchParentSize())
                        Image(painterResource(icon.foreground), null, Modifier.requiredSize(markSize))
                    }
                    Text(icon.name, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleMedium)
                    if (checked) Icon(Icons.Rounded.Check, null, tint = ink)
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().selectableGroup()) {
        SettingsPair(first = { choices(icons.take(2)) }, second = { choices(icons.drop(2)) }, minimum = 220.dp)
    }
}
