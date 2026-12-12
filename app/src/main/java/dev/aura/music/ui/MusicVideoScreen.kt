package dev.aura.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import dev.aura.music.data.Track
import dev.aura.music.playback.MusicVideoSession
import dev.aura.music.provider.MusicVideoStreams
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal val musicVideoHeaderHeight = 58.dp

@Composable
private fun videoAccent() = when (LocalPlayerControlsStyle.current.layout) {
    PlayerLayout.Classic -> Color(0xFFFFB5B5)
    PlayerLayout.Pulse, PlayerLayout.Expressive, PlayerLayout.Unique -> Color(0xFFCABDFF)
    PlayerLayout.Spotify -> Color(0xFFB4DF9D)
    PlayerLayout.Ember -> Color(0xFFFFB077)
}

@Composable
internal fun MusicVideoPlayerHeader(
    videoSelected: Boolean, onClose: () -> Unit, onMore: () -> Unit,
    onMusic: () -> Unit, onVideo: () -> Unit, modifier: Modifier = Modifier,
) {
    val ink = LocalContentColor.current
    val buttonTone = ink.copy(.10f)
    Row(modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .height(musicVideoHeaderHeight).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayerControlButton(Icons.Rounded.KeyboardArrowDown, "Close player", onClose, PlayerGesture.Close,
            tone = buttonTone)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            MusicVideoModePill(videoSelected, onMusic, onVideo)
        }
        PlayerControlButton(Icons.Rounded.MoreVert, "More options", onMore, PlayerGesture.Menu, tone = buttonTone)
    }
}

@Composable
private fun MusicVideoModePill(videoSelected: Boolean, onMusic: () -> Unit, onVideo: () -> Unit) {
    val accent = videoAccent()
    val motion = LocalInterfaceMotion.current && LocalAppMotion.current?.continuous != false
    val pulse = LocalPlayerControlsStyle.current.layout == PlayerLayout.Pulse
    val indicator = animateFloatAsState(
        if (videoSelected) 1f else 0f,
        if (!motion) snap() else if (pulse) spring(dampingRatio = .67f, stiffness = 480f) else tween(180),
        label = "Music and Video selection",
    )
    BoxWithConstraints(Modifier.widthIn(max = 154.dp).fillMaxWidth().clip(CircleShape)
        .background(Color(0xFF202026)).border(1.dp, Color.White.copy(.16f), CircleShape).padding(3.dp)) {
        val tabWidth = maxWidth / 2
        Box(Modifier.offset { IntOffset((tabWidth.toPx() * indicator.value).roundToInt(), 0) }
            .width(tabWidth).height(48.dp).clip(CircleShape).background(accent))
        Row(Modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            listOf("Music", "Video").forEachIndexed { index, label ->
                val selected = (index == 1) == videoSelected
                Box(Modifier.weight(1f).height(48.dp).clip(CircleShape)
                    .selectable(selected, role = Role.Tab, onClick = if (index == 0) onMusic else onVideo),
                    contentAlignment = Alignment.Center) {
                    Text(label, color = if (selected && accent.luminance() > .4f) Color(0xFF18151D) else Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

internal data class InlineMusicVideo(
    val playback: State<VideoPlayback>,
    val toggle: () -> Unit,
    val seek: (Long) -> Unit,
    val surface: @Composable () -> Unit,
)

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun MusicVideoNowPlaying(
    track: Track,
    session: MusicVideoSession,
    landscape: Boolean,
    playerPage: Boolean,
    lyricsVisible: Boolean,
    repeatOne: Boolean,
    sleepUntil: Long,
    resolve: suspend () -> MusicVideoStreams,
    onPlaybackFailure: () -> Unit,
    onMusic: () -> Unit,
    portrait: @Composable (InlineMusicVideo) -> Unit,
) {
    val context = LocalContext.current
    val active = LocalNavigationActive.current
    val controller = remember(session) { NativeVideoController() }
    val playback = remember(session) { mutableStateOf(VideoPlayback(positionMs = session.positionMs)) }
    val videoReady by remember(playback) { derivedStateOf { playback.value.ready } }
    val videoFailed by remember(playback) { derivedStateOf { playback.value.error } }
    var expanded by rememberSaveable(session.entryId) { mutableStateOf(false) }
    var collapseLandscape by rememberSaveable(session.entryId) { mutableStateOf(false) }
    var speed by rememberSaveable(session.entryId) { mutableFloatStateOf(1f) }
    val fullscreen = expanded || (landscape && !collapseLandscape)
    val showLandscape = landscape && playerPage
    var controlsVisible by remember { mutableStateOf(true) }
    var lastControlAction by remember { mutableIntStateOf(0) }
    var settingsOpen by remember { mutableStateOf(false) }
    var seeking by remember { mutableStateOf(false) }
    val reveal: () -> Unit = {
        controlsVisible = true
        lastControlAction++
    }
    val toggleFullscreen = {
        expanded = !fullscreen
        collapseLandscape = fullscreen && landscape
        reveal()
    }
    val togglePlayback = {
        if (playback.value.playbackRequested) controller.pause() else controller.play()
    }
    val leave = { if (fullscreen) toggleFullscreen() else onMusic() }
    val reportFailure by rememberUpdatedState(onPlaybackFailure)

    DisposableEffect(session, controller) {
        session.captureVideoClock = {
            controller.player?.let { player ->
                if (playback.value.ready) {
                    session.videoStarted = true
                    session.positionMs = player.currentPosition.coerceAtLeast(0)
                    session.videoPlaybackRequested = player.playWhenReady && player.playbackState != Player.STATE_ENDED
                }
                player.pause()
            }
        }
        onDispose { session.captureVideoClock = null }
    }
    LaunchedEffect(session.audioQuiescent, videoFailed, active) {
        if (!active) return@LaunchedEffect
        if (!videoFailed) {
            if (session.audioQuiescent) return@LaunchedEffect
            delay(3_000)
        }
        controller.pause()
        reportFailure()
    }
    LaunchedEffect(sleepUntil, controller) {
        if (sleepUntil > 0) {
            delay((sleepUntil - System.currentTimeMillis()).coerceAtLeast(0))
            controller.pause()
        }
    }
    LaunchedEffect(landscape, showLandscape) {
        if (!landscape) collapseLandscape = false
        settingsOpen = false
        seeking = false
        reveal()
    }
    LaunchedEffect(showLandscape, controlsVisible, lastControlAction, settingsOpen, seeking, videoReady) {
        if (showLandscape && controlsVisible && !settingsOpen && !seeking && videoReady) {
            delay(3_500)
            controlsVisible = false
        }
    }
    if (fullscreen && playerPage && active) ImmersiveMusicVideo(forceLandscape = expanded)
    BackHandler(enabled = active && playerPage, onBack = leave)

    val videoContent: @Composable (@Composable () -> Unit) -> Unit = { surface ->
        if (showLandscape) {
            LandscapeVideoScreen(track, playback.value, controlsVisible, fullscreen, settingsOpen, speed,
                onReveal = { if (controlsVisible) controlsVisible = false else reveal() },
                onBack = leave, onMusic = onMusic,
                onFullscreen = toggleFullscreen,
                onSettings = { settingsOpen = it; if (it) reveal() },
                onSpeed = { speed = it; settingsOpen = false; reveal() },
                onToggle = { togglePlayback(); reveal() },
                onSeek = { controller.seek(it); reveal() },
                onSeeking = { seeking = it; if (!it) reveal() },
                surface = surface,
            )
        } else {
            portrait(InlineMusicVideo(playback, togglePlayback, controller::seek) {
                PortraitVideoFrame(videoReady, toggleFullscreen, surface)
            })
        }
    }
    if (session.audioQuiescent && active) {
        NativeMusicVideo(session.positionMs, session.playOnLoad, controller,
            resolve = { NativeVideoMedia.source(context.applicationContext, resolve()) },
            onPlayback = { snapshot ->
                if (!playback.value.error) {
                    if (snapshot.ready) {
                        session.videoStarted = true
                        session.positionMs = snapshot.positionMs
                        session.videoPlaybackRequested = snapshot.playbackRequested
                        session.playOnLoad = snapshot.playbackRequested
                    }
                    playback.value = snapshot
                }
            },
            progressVisible = lyricsVisible || (playerPage && (!showLandscape || controlsVisible)),
            speed = speed,
            repeatOne = repeatOne,
            content = videoContent,
        )
    } else videoContent {}
}

@Composable
internal fun PortraitVideoFrame(
    ready: Boolean, onFullscreen: () -> Unit, surface: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val height = minOf(maxHeight, maxWidth * 9f / 16f)
        Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
            surface()
            if (!ready) VideoLoading(Modifier.align(Alignment.Center))
            Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                LandscapeVideoButton(Icons.Rounded.Fullscreen, "Full screen", onFullscreen)
            }
        }
    }
}
private tailrec fun Context.videoActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.videoActivity()
    else -> null
}

@Composable
internal fun ImmersiveMusicVideo(forceLandscape: Boolean) {
    val activity = LocalContext.current.videoActivity()
    DisposableEffect(activity, forceLandscape) {
        val previous = activity?.requestedOrientation
        if (forceLandscape && activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (forceLandscape && activity != null && previous != null) activity.requestedOrientation = previous
        }
    }
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val previous = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (previous != null) controller.systemBarsBehavior = previous
        }
    }
}

private val videoSpeeds = listOf(.75f, 1f, 1.25f, 1.5f, 2f)

@Composable
internal fun LandscapeVideoScreen(
    track: Track, playback: VideoPlayback, controlsVisible: Boolean, fullscreen: Boolean,
    settingsOpen: Boolean, speed: Float,
    onReveal: () -> Unit, onBack: () -> Unit, onMusic: () -> Unit, onFullscreen: () -> Unit,
    onSettings: (Boolean) -> Unit, onSpeed: (Float) -> Unit, onToggle: () -> Unit,
    onSeek: (Long) -> Unit, onSeeking: (Boolean) -> Unit,
    surface: @Composable () -> Unit,
) {
    val motion = LocalInterfaceMotion.current && LocalAppMotion.current?.continuous != false
    // The image is centered in the window. System insets apply only to interactive controls.
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        surface()
        if (!playback.ready && !playback.error) VideoLoading(Modifier.align(Alignment.Center))
        Box(Modifier.matchParentSize().clickable(
            interactionSource = null, indication = null, role = Role.Button,
            onClickLabel = if (controlsVisible) "Hide video controls" else "Show video controls",
            onClick = onReveal,
        ))
        AnimatedVisibility(controlsVisible, Modifier.matchParentSize(),
            enter = fadeIn(if (motion) tween(140) else snap()),
            exit = fadeOut(if (motion) tween(155) else snap()),
        ) {
            CompositionLocalProvider(LocalContentColor provides Color.White, LocalInterfaceMotion provides motion) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Black.copy(.76f), .33f to Color.Transparent,
                    .60f to Color.Transparent, 1f to Color.Black.copy(.82f),
                )).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth().align(Alignment.TopCenter), verticalAlignment = Alignment.CenterVertically) {
                        LandscapeVideoButton(Icons.Rounded.ArrowBack, "Back from video", onBack, gesture = PlayerGesture.Close)
                        Text(track.title, Modifier.weight(1f).padding(horizontal = 12.dp),
                            color = Color.White, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box {
                            LandscapeVideoButton(Icons.Rounded.Menu, "Video playback settings",
                                { onSettings(true) }, gesture = PlayerGesture.Menu)
                            DropdownMenu(expanded = settingsOpen, onDismissRequest = { onSettings(false) },
                                containerColor = Color(0xFF202024)) {
                                DropdownMenuItem(text = { Text("Playback speed", color = Color.White.copy(.72f)) },
                                    enabled = false, onClick = {})
                                for (option in videoSpeeds) {
                                    DropdownMenuItem(
                                        text = { Text(if (option == 1f) "Normal" else "${option}×", color = Color.White) },
                                        trailingIcon = if (option == speed) { { Icon(Icons.Rounded.Check, "Selected", tint = videoAccent()) } } else null,
                                        onClick = { onSpeed(option) },
                                    )
                                }
                                HorizontalDivider(color = Color.White.copy(.18f))
                                DropdownMenuItem(text = { Text("Switch to Music", color = Color.White) }, onClick = onMusic)
                            }
                        }
                    }
                    val seekable = playback.ready && playback.durationMs > 0
                    Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        LandscapeVideoButton(Icons.Rounded.Replay10, "Back 10 seconds",
                            { onSeek((playback.positionMs - 10_000).coerceAtLeast(0)) }, enabled = seekable)
                        LandscapeVideoButton(if (playback.playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (playback.playbackRequested) "Pause video" else "Play video", onToggle,
                            main = true, enabled = playback.ready, gesture = PlayerGesture.Play)
                        LandscapeVideoButton(Icons.Rounded.Forward10, "Forward 10 seconds",
                            { onSeek((playback.positionMs + 10_000).coerceAtMost(playback.durationMs)) }, enabled = seekable)
                    }
                    LandscapeTimeline(playback, fullscreen, onFullscreen, onSeek, onSeeking,
                        Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}

@Composable
private fun VideoLoading(modifier: Modifier) {
    Text("Loading video…", modifier.background(Color.Black.copy(.68f), CircleShape).padding(12.dp),
        color = Color.White, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun LandscapeTimeline(
    playback: VideoPlayback, fullscreen: Boolean, onFullscreen: () -> Unit, onSeek: (Long) -> Unit,
    onSeeking: (Boolean) -> Unit, modifier: Modifier,
) {
    val seekable = playback.ready && playback.durationMs > 0
    var drag by remember { mutableStateOf<Float?>(null) }
    val position = drag?.let { (it * playback.durationMs).toLong() } ?: playback.positionMs
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${clock(position)} / ${clock(playback.durationMs)}", color = Color.White,
            maxLines = 1, style = MaterialTheme.typography.labelMedium)
        Slider(value = if (seekable) (position.toFloat() / playback.durationMs).coerceIn(0f, 1f) else 0f,
            onValueChange = { if (drag == null) onSeeking(true); drag = it },
            onValueChangeFinished = {
                drag?.let { onSeek((it * playback.durationMs).toLong()) }
                drag = null
                onSeeking(false)
            }, enabled = seekable, modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = videoAccent(), activeTrackColor = videoAccent(),
                inactiveTrackColor = Color.White.copy(.28f)))
        LandscapeVideoButton(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
            if (fullscreen) "Exit full screen" else "Full screen", onFullscreen)
    }
}

@Composable
private fun LandscapeVideoButton(
    icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true,
    main: Boolean = false, gesture: PlayerGesture = PlayerGesture.Tap,
) {
    val layout = LocalPlayerControlsStyle.current.layout
    val shroud = LocalPlayerControlsStyle.current.classicShroud
    val corner = when (layout) {
        PlayerLayout.Classic -> 16.dp
        PlayerLayout.Ember -> 12.dp
        PlayerLayout.Pulse, PlayerLayout.Expressive, PlayerLayout.Unique -> 22.dp
        PlayerLayout.Spotify -> 32.dp
    }
    val mainTone = when (layout) {
        PlayerLayout.Classic -> shroud.button
        PlayerLayout.Spotify -> Color.White
        PlayerLayout.Ember -> EmberOrange
        else -> PulsePlum
    }
    val mainInk = when (layout) {
        PlayerLayout.Classic -> shroud.accent
        PlayerLayout.Spotify, PlayerLayout.Ember -> Color.Black
        else -> Color.White
    }
    PlayerControlButton(icon, label, onClick, gesture, Modifier.size(if (main) 64.dp else 48.dp),
        tone = if (main) mainTone else Color.Black.copy(.68f),
        ink = if (main) mainInk else Color.White,
        corner = corner, iconSize = if (main) 31.dp else 22.dp, enabled = enabled)
}
