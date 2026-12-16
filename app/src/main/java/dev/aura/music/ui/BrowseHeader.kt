package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.aura.music.R

@Composable
internal fun BrowseHeader(title: String, subtitle: String? = null, mark: Boolean = false, actions: @Composable RowScope.() -> Unit) {
    val classic = LocalClassicInterface.current
    val spotify = LocalSpotifyStyle.current
    val pulse = LocalPulseInterface.current
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (mark && LocalExpressiveInterface.current && !spotify) {
            Icon(painterResource(R.drawable.ic_aura_mark), null, Modifier.size(32.dp),
                tint = if (LocalPulseInterface.current) Color(0xFFE63C67)
                else if (LocalUniqueInterface.current) uniqueColors().plum else LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f).padding(end = 4.dp)) {
            SingleLineLabel(title, Modifier.semantics { heading() },
                style = if (pulse) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
                fontWeight = if (classic) FontWeight.Bold else FontWeight.ExtraBold)
            subtitle?.takeIf(String::isNotBlank)?.let {
                SingleLineLabel(it, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        actions()
    }
}

@Composable
internal fun BrowseAction(icon: ImageVector, label: String, onClick: () -> Unit, primary: Boolean = false) {
    val ink = LocalContentColor.current
    if (LocalEmberInterface.current && primary) {
        FilledIconButton(onClick, Modifier.size(48.dp).padding(3.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(icon, label)
        }
    } else if (LocalPulseInterface.current) {
        val tone = when {
            primary || label == "Settings" -> PulseCitron
            label == "Account" -> PulsePeriwinkle
            else -> ink.copy(alpha = .08f)
        }
        PulseIconButton(icon, label, onClick, Modifier.size(48.dp).pulseSectionButton().padding(3.dp), container = tone,
            ink = if (primary || label == "Settings" || label == "Account") Color.Black else ink)
    } else if (LocalSpotifyStyle.current) {
        SpotifyIconAction(icon, label, onClick, modifier = Modifier.size(48.dp).padding(3.dp), size = 48.dp,
            container = if (primary) spotifyAccent() else ink.copy(alpha = .08f),
            tint = if (primary) Color.Black else ink)
    } else if (LocalUniqueInterface.current) {
        UniqueIconAction(icon, label, onClick, flower = primary,
            container = if (primary) uniqueColors().plum else null,
            tint = if (primary) Color.White else ink)
    } else if (primary && LocalExpressiveInterface.current) {
        FilledIconButton(onClick, modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = expressiveAccent(), contentColor = Color.Black)) {
            Icon(icon, label)
        }
    } else if (LocalExpressiveInterface.current) {
        ExpressiveAction(icon, label, onClick = onClick)
    } else {
        val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        IconButton(onClick, modifier = Modifier.size(48.dp).expressivePressMotion(interaction),
            interactionSource = interaction) { Icon(icon, label) }
    }
}

@Composable
internal fun BrowseSearchField(query: String, placeholder: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    val pulse = LocalPulseInterface.current
    val ember = LocalEmberInterface.current
    val unique = LocalUniqueInterface.current && !LocalSpotifyStyle.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val motionStyle = LocalMotionStyle.current
    val pulseCorner by animateDpAsState(if (focused) 18.dp else 28.dp,
        if (pulse && LocalInterfaceMotion.current) motionStyle.spec(spring(dampingRatio = .76f, stiffness = 550f)) else snap(),
        label = "Pulse search corners")
    val fill = when {
        pulse && ink == Color.Black -> Color(0xFFF0E5F7)
        pulse -> Color(0xFF33253E)
        unique -> uniqueColors().glass
        else -> ink.copy(alpha = if (ember) .075f else .04f)
    }
    // All browse searches already filter as the user types. The IME action reveals the results.
    val focus = LocalFocusManager.current
    OutlinedTextField(
        query, onQuery, modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        placeholder = { SingleLineLabel(placeholder) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onQuery("") }, modifier = Modifier.padding(end = 5.dp).size(48.dp)) {
                    Box(
                        Modifier.size(30.dp).background(ink.copy(alpha = if (pulse) .13f else .06f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, "Clear search", Modifier.size(18.dp))
                    }
                }
            }
        },
        shape = RoundedCornerShape(if (pulse) pulseCorner else if (LocalExpressiveInterface.current || ember) 22.dp else 12.dp),
        interactionSource = interaction,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = if (pulse || ember) MaterialTheme.colorScheme.primary else if (unique) uniqueColors().plum else ink.copy(alpha = .65f),
            unfocusedBorderColor = ink.copy(alpha = .18f),
            focusedContainerColor = fill,
            unfocusedContainerColor = fill,
        ),
    )
}

@Composable
internal fun BrowseFilters(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Box(Modifier.padding(vertical = 6.dp)) {
        ChoiceStrip("Filter", options, selected, onSelect) { name ->
            if (name == dev.aura.music.search.ON_DEVICE_SEARCH) "Device" else name
        }
    }
}
