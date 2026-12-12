package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role

internal enum class AuraMotion { Classic, Spotify, Pulse }

internal const val MOTION_STYLE = "motionStyle"
internal val SmoothMotionEasing = CubicBezierEasing(.24f, .65f, .18f, 1f)

internal enum class MotionStyle(val label: String, val description: String, private val override: AuraMotion?) {
    MatchAppearance("Match appearance", "Follow the selected app interface and player layout.", null),
    Springy("Springy", "Controls stretch and pages bounce gently into place.", AuraMotion.Pulse),
    Smooth("Smooth", "Layers glide into place with a long, soft fade.", AuraMotion.Classic),
    Quick("Quick", "Pages switch with a short fade and buttons respond quickly.", AuraMotion.Spotify);

    fun resolve(default: AuraMotion): AuraMotion = override ?: default

    fun <T> spec(default: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> = when (this) {
        MatchAppearance -> default
        Springy -> spring(dampingRatio = .53f, stiffness = 440f)
        Smooth -> tween(370, easing = SmoothMotionEasing)
        Quick -> tween(95, easing = LinearOutSlowInEasing)
    }

    companion object {
        fun from(value: String?): MotionStyle =
            if (value == "Uniform") Smooth else entries.firstOrNull { it.name == value } ?: MatchAppearance
    }
}

internal val LocalMotionStyle = staticCompositionLocalOf { MotionStyle.MatchAppearance }

internal val LocalPlayerMotionProfile = staticCompositionLocalOf<AuraMotion?> { null }

@Composable
internal fun auraMotionProfile(): AuraMotion = LocalMotionStyle.current.resolve(LocalPlayerMotionProfile.current ?: when {
    LocalSpotifyStyle.current || LocalEmberInterface.current -> AuraMotion.Spotify
    LocalPulseInterface.current || LocalExpressiveInterface.current -> AuraMotion.Pulse
    else -> AuraMotion.Classic
})

internal fun PlayerLayout.motionProfile(): AuraMotion = when (this) {
    PlayerLayout.Classic -> AuraMotion.Classic
    PlayerLayout.Spotify, PlayerLayout.Ember -> AuraMotion.Spotify
    else -> AuraMotion.Pulse
}

/** Draw-only feedback keeps touch targets and surrounding layout fixed while pressed. */
@Composable
internal fun Modifier.expressivePressMotion(
    source: MutableInteractionSource,
    enabled: Boolean = LocalInterfaceMotion.current,
): Modifier {
    if (!enabled) return this
    val style = LocalMotionStyle.current
    val profile = auraMotionProfile()
    val pressed by source.collectIsPressedAsState()
    val target = when (style) {
        MotionStyle.Springy -> .84f
        MotionStyle.Smooth -> .96f
        MotionStyle.Quick -> .90f
        MotionStyle.MatchAppearance -> when (profile) {
            AuraMotion.Classic -> .985f
            AuraMotion.Spotify -> .955f
            AuraMotion.Pulse -> .91f
        }
    }
    val scale by animateFloatAsState(
        if (pressed) target else 1f,
        style.spec(when (profile) {
            AuraMotion.Classic -> tween(if (pressed) 115 else 180, easing = FastOutSlowInEasing)
            AuraMotion.Spotify -> tween(if (pressed) 75 else 110, easing = LinearOutSlowInEasing)
            AuraMotion.Pulse -> spring(dampingRatio = .58f, stiffness = 520f)
        }),
        label = "press feedback",
    )
    return drawWithContent { scale(scale) { this@drawWithContent.drawContent() } }
}

@Composable
internal fun Modifier.styledClickable(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return expressivePressMotion(interaction)
        .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onClick)
}
