@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package dev.aura.music.ui

import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import dev.aura.music.*
import dev.aura.music.data.*
import dev.aura.music.importing.*
import dev.aura.music.provider.*
import kotlin.math.*
import kotlinx.coroutines.*

internal fun clock(ms: Long): String {
    val sec = (ms / 1000).coerceAtLeast(0)
    return "${sec/60}:${(sec%60).toString().padStart(2,'0')}"
}

internal fun artworkBackground(bitmap: android.graphics.Bitmap): Color =
    Color(Palette.from(bitmap).clearFilters().generate().getDominantColor(0xFF222126.toInt()))

private val playerLooks = dev.aura.music.artwork.SharedArtworkCache<PlayerLook>(12)

internal fun cachedCoverAccents(artwork: String): List<Color>? = playerLooks.peek(artwork)?.accents

@Composable
internal fun rememberPlayerLook(artwork: String?): PlayerLook {
    val image = downloadedArtwork(artwork)
    val context = LocalContext.current.applicationContext
    var look by remember(image) {
        mutableStateOf(image?.let(playerLooks::peek) ?: playerLook(Color(0xFF222126)))
    }
    LaunchedEffect(image) {
        if (image == null) return@LaunchedEffect
        val result = try {
            playerLooks.get(image) {
                withContext(Dispatchers.IO) {
                    val request = ImageRequest.Builder(context)
                        .data(dev.aura.music.artwork.artworkAtSize(image, 320))
                        .allowHardware(false).size(128).build()
                    val loaded = context.imageLoader.execute(request) as? SuccessResult
                    val bitmap = (loaded?.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
                    val palette = Palette.from(bitmap).clearFilters().maximumColorCount(12).generate()
                    val base = Color(palette.getDominantColor(0xFF222126.toInt()))
                    val colours = listOfNotNull(palette.vibrantSwatch?.rgb, palette.mutedSwatch?.rgb) +
                        palette.swatches.sortedByDescending { it.population }.map { it.rgb }
                    playerLook(base, colours.distinct().take(3).map(::Color).ifEmpty { listOf(base) })
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
        if (result != null) look = result
    }
    return look
}

@Composable
internal fun PlayerInterface(controls: PlayerControlsStyle, ink: Color, content: @Composable () -> Unit) {
    val layout = controls.layout
    val spotifyBrowsing = LocalSpotifyStyle.current
    val material = layout == PlayerLayout.Expressive
    val unique = layout.usesUniqueLayout
    val spotify = layout == PlayerLayout.Spotify
    val ember = layout == PlayerLayout.Ember
    CompositionLocalProvider(
        LocalPlayerControlsStyle provides controls,
        LocalPlayerMotionProfile provides layout.motionProfile(),
        LocalInterfaceMotion provides controls.motion,
        LocalContentColor provides ink,
        LocalSpotifyStyle provides spotify,
        LocalEmberInterface provides ember,
        LocalPulseInterface provides (!ember && LocalPulseInterface.current),
        LocalUniqueInterface provides (unique || (!ember && !material && !spotifyBrowsing && LocalUniqueInterface.current)),
        LocalExpressiveInterface provides (material || unique || spotify || (!ember && !spotifyBrowsing && LocalExpressiveInterface.current)),
        content = content,
    )
}

@Composable
internal fun NowPlaying(
    vm: MainViewModel,
    onArtist: (Track) -> Unit = {},
    onAppearance: () -> Unit = {},
    artworkModifier: Modifier = Modifier,
    onClose: () -> Unit,
) {
    val t = vm.current ?: return
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf("Player") }
    var menu by rememberSaveable { mutableStateOf(false) }
    var timer by rememberSaveable { mutableStateOf(false) }
    var sharingArtwork by remember { mutableStateOf<dev.aura.music.data.Track?>(null) }
    var feedback by rememberSaveable(t.id) { mutableStateOf(false) }
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val active = LocalNavigationActive.current
    val dataSaver = dev.aura.music.playback.dataSaverEnabled(prefs)
    val limitVideo = dataSaver || lowEnergyOptionEnabled(prefs, LOW_ENERGY_VIDEO)
    val videoOnline by vm.graph.musicVideos.online.collectAsStateWithLifecycle(initialValue = false)
    val catalogueGroups by vm.graph.musicVideos.catalogueGroups.collectAsStateWithLifecycle()
    val videoRecording = remember(t.id, catalogueGroups) {
        catalogueGroups.firstOrNull { t.id in it } ?: setOf(t.id)
    }
    var videoId by remember(t.id, t.artist, t.title, t.duration, t.source, videoRecording) { mutableStateOf<String?>(null) }
    LaunchedEffect(t.id, t.artist, t.title, t.duration, t.source, videoRecording, active, videoOnline) {
        if (!active || !videoOnline) {
            videoId = null
            return@LaunchedEffect
        }
        videoId = try {
            vm.graph.musicVideos.find(t, videoRecording)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }
    val videoSession = vm.musicVideoSession?.takeIf { it.trackId == t.id }
    val audioProgressVisible = active && videoSession == null && (page == "Player" || page == "Lyrics")
    DisposableEffect(vm, audioProgressVisible) {
        vm.setNowPlayingProgressVisible(audioProgressVisible)
        onDispose { vm.setNowPlayingProgressVisible(false) }
    }
    var stayInMusicInLandscape by rememberSaveable(t.id) { mutableStateOf(false) }
    LaunchedEffect(landscape, videoId, active, limitVideo, page) {
        if (!landscape) stayInMusicInLandscape = false
        if (active && landscape && !limitVideo && !stayInMusicInLandscape && page == "Player") {
            videoId?.let { vm.showMusicVideo(t, it, autoplay = vm.playbackRequested) }
        }
    }
    val backdropMode = playerBackdropMode(prefs, landscape || videoSession != null)
    val coverLook = rememberPlayerLook(t.artwork)
    val interfaceMotion = LocalInterfaceMotion.current
    val controlsStyle = playerControlsStyle(prefs, interfaceMotion)
    val layout = controlsStyle.layout
    val look = playerPresetLook(
        coverLook, layout, backdropMode.fullCover, playerUsesLightTheme(prefs), controlsStyle.classicShroud,
    )
    val fullScreenCover = backdropMode.fullCover
    val navigationMotion = controlsStyle.motion
    val artworkMotion = LocalAppMotion.current?.artwork ?: (navigationMotion && prefs["effects"] != "Lite")
    val moving = videoSession == null && artworkMotion && vm.playing
    val context = LocalContext.current
    val lyricPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                vm.task {
                    val text =
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                                it.readText()
                            }
                        }
                    if (text != null) vm.loadLyricFile(text)
                }
        }
    val c = look.foreground
    val scheme =
        if (c == Color.Black)
            lightColorScheme(
                primary = c,
                onPrimary = Color.White,
                background = look.background,
                surface = look.background,
                onBackground = c,
                onSurface = c,
                secondary = c,
            )
        else
            darkColorScheme(
                primary = c,
                onPrimary = Color.Black,
                background = look.background,
                surface = look.background,
                onBackground = c,
                onSurface = c,
                secondary = c,
            )
    val uniquePlayer = layout.usesUniqueLayout
    val spotifyPlayer = layout == PlayerLayout.Spotify
    val ember = layout == PlayerLayout.Ember
    val spotifyBrowsing = LocalSpotifyStyle.current
    MaterialTheme(
        colorScheme = when {
            spotifyPlayer -> spotifyColorScheme(look)
            ember -> emberColorScheme(look)
            else -> scheme
        },
        typography = when {
            uniquePlayer || spotifyPlayer -> uniqueTypography()
            spotifyBrowsing -> Typography()
            else -> MaterialTheme.typography
        },
    ) {
        PlayerInterface(controlsStyle, c) {
            val showModeHeader = active && (videoSession != null || (videoOnline && videoId != null)) &&
                !(landscape && videoSession != null)
            val chooseVideo: () -> Unit = { videoId?.let { vm.showMusicVideo(t, it) } }
            val chooseMusic: () -> Unit = {
                stayInMusicInLandscape = landscape
                vm.leaveMusicVideo(returnToMusic = true)
            }
            val previousTrack = { vm.leaveMusicVideo(returnToMusic = true); vm.previous() }
            val nextTrack = { vm.leaveMusicVideo(returnToMusic = true); vm.next() }
            val playerPages: @Composable (InlineMusicVideo?) -> Unit = { inlineVideo ->
                NavigationPages(
                    page = page,
                    previous = "Player".takeIf { page != "Player" },
                    onBack = { page = "Player" },
                    motion = navigationMotion,
                    surface = look.background,
                    direction = { _, target -> if (target == "Player") -1 else 1 },
                    modifier = Modifier.fillMaxSize(),
                    backdrop = {
                        if (inlineVideo != null) Box(Modifier.fillMaxSize().background(look.background))
                        else if (ember) EmberPlayerBackdrop(look, t.artwork, backdropMode, moving)
                        else if (landscape) Box(Modifier.fillMaxSize().background(look.background))
                        else if (backdropMode.spotifyLiveBlur) SpotifyLiveBackdrop(look, t.artwork, artworkMotion)
                        else if (spotifyPlayer && !fullScreenCover && !backdropMode.blurredCover) SpotifyBackdrop(look)
                        else if (layout == PlayerLayout.Pulse && !fullScreenCover && !backdropMode.blurredCover) SpotifyBackdrop(look)
                        else if (uniquePlayer && !fullScreenCover && !backdropMode.blurredCover) UniqueBackdrop(look, moving)
                        else {
                            val shroud = controlsStyle.classicShroud.takeIf { layout == PlayerLayout.Classic }
                            ArtworkBackdrop(look, moving && !backdropMode.blurredCover, artwork = t.artwork,
                                fullScreenCover = fullScreenCover, classicShroud = shroud)
                            if (backdropMode.blurredCover) PlayerSoftCover(t.artwork, look.foreground, shroud)
                        }
                    },
                ) { visiblePage ->
                    when (visiblePage) {
                        "Player" -> {
                            val video = inlineVideo?.playback?.value
                            val elapsed = video?.positionMs ?: vm.position
                            val lyricIndex = activeLyricIndex(vm.lyricLines,
                                elapsed + dev.aura.music.lyrics.effectiveLyricOffset(prefs, t.id))
                            Box(Modifier.fillMaxSize().padding(top = if (showModeHeader) musicVideoHeaderHeight else 0.dp)) {
                                PlayerMainScreen(
                                    PlayerViewState(
                                        t, video?.playing ?: vm.playing, video?.buffering ?: vm.buffering,
                                        elapsed, video?.durationMs ?: vm.duration,
                                        saved.any { it.trackId == t.id && it.liked },
                                        vm.shuffle, vm.repeat, vm.sleepUntil,
                                        vm.playbackError.takeIf { video == null },
                                        vm.lyricLines.getOrNull(lyricIndex)?.text?.takeIf { it.isNotBlank() },
                                        playbackRequested = video?.playbackRequested ?: vm.playbackRequested,
                                        nextLyric = if (spotifyPlayer && lyricIndex >= 0)
                                            vm.lyricLines.getOrNull(lyricIndex + 1)?.text?.takeIf { it.isNotBlank() } else null,
                                    ),
                                    look,
                                    PlayerActions(
                                        toggle = inlineVideo?.toggle ?: vm::toggle,
                                        previous = previousTrack,
                                        next = nextTrack,
                                        like = { vm.like(t) },
                                        shuffle = vm::toggleShuffle,
                                        repeat = vm::toggleRepeat,
                                        seek = inlineVideo?.seek ?: vm::seek,
                                        lyrics = { page = "Lyrics" },
                                        queue = { page = "Queue" },
                                        timer = { timer = true },
                                        more = { menu = true },
                                        close = onClose,
                                        artist = { onArtist(t) },
                                    ),
                                    motion = navigationMotion,
                                    artworkModifier = artworkModifier,
                                    fullScreenCover = fullScreenCover,
                                    showHeader = !showModeHeader,
                                    video = inlineVideo?.surface,
                                )
                            }
                        }
                        else ->
                            Column(
                                Modifier.fillMaxSize()
                                    .background(if (fullScreenCover) coverReadabilityScrim(c) else Color.Transparent)
                                    .safeDrawingPadding()
                                    .padding(horizontal = pageInset())
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().height(56.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PlayerControlButton(Icons.Rounded.KeyboardArrowDown, "Back to player", { page = "Player" },
                                        PlayerGesture.Close, tone = if (layout == PlayerLayout.Pulse) c.copy(.10f) else Color.Transparent)
                                    SongTitle(t.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                                        fontFamily = if (layout == PlayerLayout.Classic) FontFamily.Serif else null)
                                    PlayerControlButton(Icons.Rounded.Timer, "Sleep timer", { timer = true }, PlayerGesture.Timer,
                                        tone = if (layout == PlayerLayout.Pulse) c.copy(.10f) else Color.Transparent)
                                }
                                Box(Modifier.weight(1f)) {
                                    if (visiblePage == "Queue") QueueView(vm)
                                    else LyricsView(vm, prefs, c, inlineVideo, previousTrack, nextTrack)
                                }
                            }
                    }
                }
            }
            Box(Modifier.fillMaxSize()) {
                if (videoSession == null) playerPages(null)
                else {
                    val lowerPower = limitVideo || prefs["effects"] == "Lite" || LocalAppMotion.current?.batterySaver == true
                    MusicVideoNowPlaying(t, videoSession, landscape,
                        playerPage = page == "Player",
                        lyricsVisible = page == "Lyrics",
                        repeatOne = vm.repeat == androidx.media3.common.Player.REPEAT_MODE_ONE,
                        sleepUntil = vm.sleepUntil,
                        resolve = { vm.graph.resolveMusicVideo(videoSession.videoId, lowerPower) },
                        onPlaybackFailure = {
                            if (vm.musicVideoSession === videoSession) {
                                stayInMusicInLandscape = landscape
                                videoId = null
                                vm.failMusicVideo(videoSession)
                            }
                        },
                        onMusic = chooseMusic,
                        portrait = playerPages,
                    )
                }
                if (showModeHeader && page == "Player") {
                    MusicVideoPlayerHeader(videoSession != null, onClose, { menu = true }, chooseMusic, chooseVideo,
                        Modifier.align(Alignment.TopCenter))
                }
            }
            if (timer)
                PlayerOptionsContainer("Sleep timer",look.background,c,{timer=false}) {
                    SleepTimerPanel(
                        if (vm.sleepUntil > 0)
                            ((vm.sleepUntil - System.currentTimeMillis() + 59999) / 60000)
                                .toInt()
                                .coerceAtLeast(1)
                        else 0
                    ) {
                        vm.sleep(it)
                        timer = false
                    }
                }
            if (menu) {
                val custom = if (LocalGlassWindow.current != null)
                    LocalDockColours.current.background ?: LocalBrowseColour.current else null
                val menuInk = custom?.readableInk() ?: c
                PlayerOptionsContainer("Player options", custom ?: look.background, menuInk, { menu = false }) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SongTitle(t.title, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                            fontFamily = if (layout == PlayerLayout.Classic) FontFamily.Serif else null)
                        SingleLineLabel(t.artist, color = menuInk.copy(.85f))
                        Spacer(Modifier.height(16.dp))
                        vm.playbackError?.let {
                            Text(it, fontSize = 12.sp)
                            PlayerDetailAction(Icons.Rounded.Refresh, "Retry playback") {
                                vm.toggle()
                                menu = false
                            }
                        }
                        TrackDownloadMenu(vm, t, dismiss = { menu = false }) { icon, label, select ->
                            PlayerDetailAction(icon, label, select)
                        }
                        if (LocalSimpleInterface.current) {
                            PlayerDetailAction(Icons.Rounded.Shuffle, if (vm.shuffle) "Turn shuffle off" else "Shuffle") {
                                vm.toggleShuffle()
                                menu = false
                            }
                            PlayerDetailAction(Icons.Rounded.Repeat, when (vm.repeat) {
                                1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off"
                            }) {
                                vm.toggleRepeat()
                                menu = false
                            }
                        }
                        if (!LocalSimpleInterface.current) PlayerDetailAction(Icons.Rounded.Share, "Share artwork") {
                            sharingArtwork = t
                            menu = false
                        }
                        if (!LocalSimpleInterface.current) PlayerDetailAction(Icons.Rounded.Tune, "Your Mix feedback") {
                            feedback = true
                            menu = false
                        }
                        PlayerDetailAction(Icons.Rounded.Favorite, "Like / unlike") {
                            vm.like(t)
                            menu = false
                        }
                        PlayerDetailAction(Icons.Rounded.Timer, "Sleep timer") {
                            menu = false
                            timer = true
                        }
                        PlayerDetailAction(Icons.Rounded.Palette, "Player appearance") {
                            menu = false
                            onAppearance()
                        }
                        if (!LocalSimpleInterface.current) PlayerDetailAction(Icons.Rounded.Subtitles, "Open lyric file") {
                            lyricPicker.launch(arrayOf("text/*", "application/octet-stream"))
                            menu = false
                        }
                    }
                }
            }
        }
    }
    sharingArtwork?.let { track ->
        ShareCardDialog(track, emptyList(), 0, layout, onClose = { sharingArtwork = null },
            onError = { vm.notify("Couldn’t share the image") })
    }
    if (feedback) MixFeedbackDialog(t, vm, onClose = { feedback = false })
}

@Composable
internal fun LyricsView(
    vm: MainViewModel, prefs: Map<String, String>, foreground: Color,
    video: InlineMusicVideo? = null,
    previous: () -> Unit = vm::previous,
    next: () -> Unit = vm::next,
) {
    val videoState = video?.playback?.value
    val playbackRequested = videoState?.playbackRequested ?: vm.playbackRequested
    val position = videoState?.positionMs ?: vm.position
    val seek = video?.seek ?: vm::seek
    val context = LocalContext.current
    val offset = dev.aura.music.lyrics.effectiveLyricOffset(prefs, vm.current?.id)
    val layout = LocalPlayerControlsStyle.current.layout
    val motion = LocalInterfaceMotion.current
    val shroud = LocalPlayerControlsStyle.current.classicShroud
    var timingOpen by rememberSaveable { mutableStateOf(false) }
    var lyricShare by remember { mutableStateOf<LyricCardSource?>(null) }
    AdaptiveLyricsLayout(
        lyrics = { modifier -> Box(modifier) {
            when {
                vm.lyricLoading && vm.lyricLines.isEmpty() -> {
                    if (layout == PlayerLayout.Pulse) PulseProgressBar(Modifier.align(Alignment.Center).fillMaxWidth(.64f))
                    else CircularProgressIndicator(color = foreground, modifier = Modifier.align(Alignment.Center))
                }
                vm.lyricError != null ->
                    Empty("Couldn't load lyrics", vm.lyricError!!, "Retry") { vm.loadLyrics() }
                vm.lyricLines.isEmpty() ->
                    Empty(
                        if (vm.lyricInstrumental) "Just the music." else "No lyrics yet.",
                        if (vm.lyricInstrumental)
                            "LRCLIB identifies this recording as instrumental."
                        else
                            "No matching lyrics were found. You can open an LRC file from the player menu.",
                    )
                else ->
                    key(vm.current?.id) {
                        LyricsPanel(
                            vm.lyricLines,
                            position + offset,
                            vm.lyricSource,
                            foreground,
                            !motion,
                            videoState?.playing ?: vm.playing,
                            prefs["lyricSize"]?.toFloatOrNull() ?: 32f,
                            onSeek = { seek((it - offset).coerceAtLeast(0)) },
                            onSource = {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        android.net.Uri.parse("https://lrclib.net"),
                                    )
                                )
                            },
                        )
                    }
            }
        } },
        timing = { Column {
            val hasTimings = vm.lyricLines.any { it.time != null }
            if (vm.lyricLines.isNotEmpty()) ChoiceRow(if (hasTimings) 2 else 1) {
                TextButton(
                    onClick = {
                        val track = vm.current
                        val lyrics = vm.lyricLines
                        if (track != null && lyrics.isNotEmpty()) lyricShare = LyricCardSource(
                            track, lyrics.map { it.text }, activeLyricIndex(lyrics, position + offset).coerceAtLeast(0),
                        )
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 7.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = foreground),
                ) { ActionLabel("Share lyrics") }
                if (hasTimings) TextButton(onClick = { timingOpen = !timingOpen },
                    modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 5.dp, vertical = 7.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = foreground)) {
                    ActionLabel(if (timingOpen) "Hide timing" else "Lyric timing")
                }
            }
            if (hasTimings) {
                if (timingOpen) LyricTimingControls(
                    dev.aura.music.lyrics.songLyricOffset(prefs, vm.current?.id), foreground,
                    earlier = { vm.adjustLyricTiming(250) }, later = { vm.adjustLyricTiming(-250) },
                    reset = { vm.adjustLyricTiming(0, reset = true) },
                )
            }
        } },
        controls = {
            BoxWithConstraints(Modifier.fillMaxWidth().height(66.dp)) {
                val gap = if (maxWidth >= 140.dp) 6.dp else 4.dp
                val side = ((maxWidth - gap * 2) / 3).coerceIn(0.dp, 48.dp)
                val center = (maxWidth - side * 2 - gap * 2).coerceIn(0.dp, 64.dp)
                val accent = if (layout == PlayerLayout.Classic) shroud.detailAccent(foreground) else foreground
                val background = when (layout) {
                    PlayerLayout.Classic -> shroud.button
                    PlayerLayout.Spotify -> spotifyAccent()
                    PlayerLayout.Ember -> EmberOrange
                    else -> PulsePlum
                }
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides side) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        PlayerControlButton(Icons.Rounded.SkipPrevious, "Previous track", previous, PlayerGesture.Previous,
                            Modifier.size(side, 48.dp), ink = accent)
                        PlayerControlButton(if (playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (playbackRequested) "Pause" else "Play", video?.toggle ?: vm::toggle, PlayerGesture.Play,
                            Modifier.size(center, 48.dp), ink = when (layout) {
                                PlayerLayout.Classic -> shroud.accent
                                PlayerLayout.Spotify, PlayerLayout.Ember -> Color.Black
                                else -> Color.White
                            }, tone = background, corner = if (layout == PlayerLayout.Pulse) 24.dp else 15.dp)
                        PlayerControlButton(Icons.Rounded.SkipNext, "Next track", next, PlayerGesture.Next,
                            Modifier.size(side, 48.dp), ink = accent)
                    }
                }
            }
        },
    )
    lyricShare?.let { share ->
        ShareCardDialog(share.track, share.lines, share.index, layout,
            onClose = { lyricShare = null }, onError = { vm.notify("Couldn’t share the image") })
    }
}

private data class LyricCardSource(val track: dev.aura.music.data.Track, val lines: List<String>, val index: Int)

@Composable
internal fun QueueView(vm: MainViewModel) {
    val active = vm.queue.find { it.id == vm.controller?.currentMediaItem?.mediaId }
    val upcoming = vm.upcomingQueue
    var playlistSnapshot by remember { mutableStateOf<List<Track>>(emptyList()) }
    val prefs by vm.settings.collectAsStateWithLifecycle()
    UpcomingQueuePanel(
        active,
        upcoming,
        vm.shuffle,
        vm.repeat,
        vm::toggleShuffle,
        vm::toggleRepeat,
        vm::clearQueue,
        vm::playQueue,
        vm::removeQueue,
        vm::moveQueue,
        message = vm.queueError,
        onPlace = vm::placeQueue,
        infinite=prefs["infinitePlayback"]=="true",
        onInfinite={vm.set("infinitePlayback",it.toString())},
        onSavePlaylist = { playlistSnapshot = (listOfNotNull(active) + upcoming).map { it.track } },
        priorityIds = vm.priorityQueueIds,
        onPriorityCopy = { vm.enqueue(it.track, next = true) },
    )
    if (playlistSnapshot.isNotEmpty()) {
        NameDialog(
            title = "Save queue as playlist",
            initial = "",
            onDismiss = { playlistSnapshot = emptyList() },
            extra = { Text("Includes the current song and the songs up next.") },
        ) { title ->
            val songs = playlistSnapshot
            playlistSnapshot = emptyList()
            vm.saveQueuePlaylist(title, songs)
        }
    }
}
