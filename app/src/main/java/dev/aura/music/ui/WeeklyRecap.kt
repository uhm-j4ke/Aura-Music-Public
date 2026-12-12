package dev.aura.music.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import dev.aura.music.analytics.ListeningSummary
import dev.aura.music.analytics.ListeningWeek
import dev.aura.music.analytics.listeningAge
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlinx.coroutines.launch

internal data class RecapDesign(
    val appearance: InterfaceStyle,
    val tones: List<Pair<Color, Color>>,
    val ink: Color,
    val corner: Dp,
    val display: FontFamily,
    val weight: FontWeight,
    val imageSize: Dp,
) {
    val pulse get() = appearance == InterfaceStyle.Pulse
    val classic get() = appearance == InterfaceStyle.Classic
}

private val pulseRecap = RecapDesign(InterfaceStyle.Pulse,
    listOf(
        Color(0xff39138a) to Color(0xfff8f66e), Color(0xff610b58) to Color(0xffffa672),
        Color(0xff075653) to Color(0xffb3fb9c), Color(0xff13297d) to Color(0xffb7dcff),
        Color(0xff4e166a) to Color(0xffffbee3), Color(0xff432179) to Color(0xffded0ff),
    ),
    Color(0xfffff7ff), 26.dp, FontFamily.SansSerif, FontWeight.Black, 195.dp)
private val classicRecap = RecapDesign(InterfaceStyle.Classic,
    listOf(
        Color(0xffffedc1) to Color(0xff783a17), Color(0xffffe1ce) to Color(0xff852d3b),
        Color(0xfff6e2f2) to Color(0xff653779), Color(0xffdde9ff) to Color(0xff2b4e86),
        Color(0xffedf0d2) to Color(0xff406234), Color(0xffffe9d6) to Color(0xff88432b),
    ),
    Color(0xff2e1d24), 20.dp, FontFamily.Serif, FontWeight.Bold, 168.dp)
private val spotifyRecap = RecapDesign(InterfaceStyle.Spotify,
    listOf(
        Color(0xff122719) to Color(0xffc9fb6b), Color(0xff122b20) to Color(0xff89ef9b),
        Color(0xff10342d) to Color(0xff85f5cc), Color(0xff142939) to Color(0xff8ddfff),
        Color(0xff232e15) to Color(0xffd1f97d), Color(0xff22283c) to Color(0xffb9c8ff),
    ),
    Color(0xfff3fff6), 14.dp, FontFamily.SansSerif, FontWeight.ExtraBold, 172.dp)
private val emberRecap = RecapDesign(InterfaceStyle.Ember,
    listOf(
        Color(0xff301923) to Color(0xffffa057), Color(0xff412018) to Color(0xffffb386),
        Color(0xff34243d) to Color(0xffffafc9), Color(0xff442725) to Color(0xffffd187),
        Color(0xff352035) to Color(0xffecadf5), Color(0xff3b211b) to Color(0xffffaa75),
    ),
    Color(0xfffff4ea), 18.dp, FontFamily.SansSerif, FontWeight.ExtraBold, 176.dp)

internal fun recapDesign(appearance: InterfaceStyle) = when (appearance) {
    InterfaceStyle.Classic -> classicRecap
    InterfaceStyle.Spotify -> spotifyRecap
    InterfaceStyle.Ember -> emberRecap
    else -> pulseRecap
}

internal data class RecapMotionProfile(val lift: Float, val tilt: Float, val drift: Float, val cycleMillis: Int)

internal fun recapMotionProfile(style: MotionStyle, appearance: InterfaceStyle): RecapMotionProfile {
    val default = when (appearance) {
        InterfaceStyle.Classic -> AuraMotion.Classic
        InterfaceStyle.Spotify, InterfaceStyle.Ember -> AuraMotion.Spotify
        else -> AuraMotion.Pulse
    }
    return when (style.resolve(default)) {
        AuraMotion.Pulse -> RecapMotionProfile(1.12f, 11f, 1f, 9_800)
        AuraMotion.Classic -> RecapMotionProfile(.67f, 3f, .78f, 15_000)
        AuraMotion.Spotify -> RecapMotionProfile(.26f, 0f, .56f, 11_800)
    }
}

internal fun recapStaggerStep(enabled: Boolean, part: Int): Int = if (enabled) part else 0

private class RecapLanding(val page: Int, val direction: Int, val strength: Float) {
    val phase = Animatable(0f)
}

@Composable
internal fun WeeklyRecap(
    recap: ListeningSummary, week: ListeningWeek, releaseYears: Map<String, Int>,
    yearsLoading: Boolean, canLoadYears: Boolean, onLoadYears: () -> Unit, onClose: () -> Unit,
    initialPage: Int = 0,
    appearance: InterfaceStyle = InterfaceStyle.Pulse,
    onShare: (() -> Unit)? = null,
) {
    val design = recapDesign(appearance)
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = design.classic
                isAppearanceLightNavigationBars = design.classic
            }
        }
    }
    val pager = rememberPagerState(initialPage) { design.tones.size }
    val motion = LocalInterfaceMotion.current
    val style = LocalMotionStyle.current
    val profile = remember(style, appearance) { recapMotionProfile(style, appearance) }
    val stagger = LocalStaggeredEntrances.current
    var landing by remember { mutableStateOf<RecapLanding?>(null) }
    LaunchedEffect(landing, motion, profile) {
        val arrival = landing ?: return@LaunchedEffect
        if (motion) {
            arrival.phase.animateTo(1f, tween((170 + 265 * profile.lift).toInt(), easing = LinearEasing))
        }
        landing = null
    }
    val scope = rememberCoroutineScope()
    val fontScale = LocalDensity.current.fontScale
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val artwork = recap.songs.firstOrNull()?.track?.artwork
    val page = pager.currentPage
    val animation: FiniteAnimationSpec<Float> = remember(motion, style, appearance) {
        if (motion) style.spec(when (appearance) {
            InterfaceStyle.Pulse -> spring(dampingRatio = .68f, stiffness = 390f)
            InterfaceStyle.Spotify -> tween(175)
            else -> tween(325, easing = SmoothMotionEasing)
        }) else snap()
    }
    val shift: (Int) -> Unit = { step ->
        scope.launch {
            val next = (pager.currentPage + step).coerceIn(0, design.tones.lastIndex)
            if (motion) pager.animateScrollToPage(next, animationSpec = animation)
            else pager.scrollToPage(next)
        }
    }
    val movingBackdrop = motion && (LocalAppMotion.current?.artwork != false)
    CompositionLocalProvider(LocalContentColor provides design.ink) {
        Box(Modifier.fillMaxSize()) {
            RecapStoryBackground(
                design, artwork.takeUnless { landscape },
                animate = movingBackdrop && !pager.isScrollInProgress, motion = profile,
                position = {
                    if (movingBackdrop) pager.currentPage + pager.currentPageOffsetFraction else pager.currentPage.toFloat()
                },
            )
            val pagerFling = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = animation)
            val fling = remember(pagerFling, motion, pager) {
                if (!motion) pagerFling else object : TargetedFlingBehavior {
                    override suspend fun ScrollScope.performFling(
                        initialVelocity: Float, onRemainingDistanceUpdated: (Float) -> Unit,
                    ): Float {
                        landing = null
                        val start = pager.settledPage
                        val strength = recapFlickStrength(initialVelocity, pager.layoutInfo.pageSize)
                        val remaining = with(pagerFling) { performFling(initialVelocity, onRemainingDistanceUpdated) }
                        val end = pager.currentPage
                        if (end != start && strength > 0f) {
                            landing = RecapLanding(end, (end - start).coerceIn(-1, 1), strength)
                        }
                        return remaining
                    }
                }
            }
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), flingBehavior = fling) { index ->
                val (tone, accent) = design.tones[index]
                val layers: (Int) -> Modifier = { part ->
                    recapLayer(pager, index, recapStaggerStep(stagger, part), motion, profile) { landing }
                }
                val stage = if (motion) Modifier.graphicsLayer {
                    // Use the pager for input and settling while keeping the story on one stage.
                    translationY = -pager.getOffsetDistanceInPages(index) * pager.layoutInfo.pageSize
                } else Modifier
                Box(Modifier.fillMaxSize().then(stage)) {
                    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                        val compact = maxHeight < 540.dp
                        val chrome = if (compact) 60.dp else 82.dp
                        val room = (maxHeight - chrome * 2).coerceAtLeast(0.dp)
                        val scroll = rememberScrollState()
                        val scrollable = compact || fontScale > 1.2f
                        Column(
                            Modifier.fillMaxSize().padding(horizontal = if (compact) 24.dp else 32.dp, vertical = chrome)
                                .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)
                                .heightIn(min = room),
                            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 13.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            RecapSlide(index, recap, week, tone, accent, releaseYears, yearsLoading, canLoadYears,
                                onLoadYears, compact, design, layers)
                        }
                    }
                }
            }
            RecapHeader(week, design, page, onClose, Modifier.align(Alignment.TopCenter), motion, style, onShare)
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding()
                .padding(horizontal = 15.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                RecapButton(onClick = { shift(-1) }, enabled = page > 0) {
                    Icon(Icons.Rounded.KeyboardArrowUp, "Previous recap card")
                }
                Text("${page + 1} of ${design.tones.size}", style = MaterialTheme.typography.labelMedium)
                RecapButton(onClick = { if (page == design.tones.lastIndex) onClose() else shift(1) }) {
                    Icon(if (page == design.tones.lastIndex) Icons.Rounded.Close else Icons.Rounded.KeyboardArrowDown,
                        if (page == design.tones.lastIndex) "Finish recap" else "Next recap card")
                }
            }
        }
    }
}

private fun recapLayer(
    pager: PagerState, index: Int, part: Int, motion: Boolean, profile: RecapMotionProfile,
    landing: () -> RecapLanding?,
): Modifier {
    if (!motion) return Modifier
    return Modifier.graphicsLayer {
        val offset = pager.getOffsetDistanceInPages(index)
        val reveal = recapEntryProgress(offset, part)
        val travel = recapLayerTravel(offset, reveal) * profile.lift
        val arrival = landing()?.takeIf { it.page == index && !pager.isScrollInProgress }
        val pop = if (arrival == null) 0f else
            recapLandingPulse(arrival.phase.value, part) * arrival.strength * profile.lift
        translationY = (88 + 9 * part).dp.toPx() * travel - 30.dp.toPx() * pop * (arrival?.direction ?: 0)
        translationX = (if (part % 2 == 0) 8.dp else (-8).dp).toPx() * travel
        alpha = reveal * reveal
        scaleX = 1f - (1f - reveal) * (.12f + .014f * part) * profile.lift + .17f * pop
        scaleY = scaleX
        if (part == 1) rotationZ = travel * profile.tilt / profile.lift
    }
}

@Composable
private fun RecapButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(onClick, modifier = Modifier.expressivePressMotion(interaction, enabled && LocalInterfaceMotion.current),
        enabled = enabled, interactionSource = interaction, content = content)
}

@Composable
private fun RecapHeader(
    week: ListeningWeek, design: RecapDesign, page: Int, onClose: () -> Unit, modifier: Modifier,
    motion: Boolean, style: MotionStyle, onShare: (() -> Unit)?,
) {
    val accent = design.tones[page].second
    Column(modifier.fillMaxWidth().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("AURA WEEKLY", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text(weekLabel(week),
                    style = MaterialTheme.typography.bodyMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                onShare?.let { RecapButton(onClick = it) { Icon(Icons.Rounded.Share, "Share weekly recap") } }
                RecapButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close recap") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            design.tones.indices.forEach { index ->
                val target = if (index <= page) accent else design.ink.copy(.20f)
                val segment by animateColorAsState(target, if (motion) style.spec(tween(190)) else snap(),
                    label = "recap step")
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape)
                    .background(segment))
            }
        }
    }
}

@Composable
private fun RecapSlide(
    index: Int, summary: ListeningSummary, week: ListeningWeek, tone: Color, accent: Color,
    years: Map<String, Int>, loading: Boolean, canLoadYears: Boolean, onLoadYears: () -> Unit,
    compact: Boolean, design: RecapDesign, layer: (Int) -> Modifier,
) {
    val heading = when (index) {
        0 -> "The week in sound"
        1 -> "On repeat"
        2 -> "Your top artists"
        3 -> "Your listening rhythm"
        4 -> "Your listening animal"
        else -> "Your listening age"
    }
    StoryLabel(heading, tone, accent, design, layer(0))
    when (index) {
        0 -> {
            BigRecapText(listeningDuration(summary.totalMillis), compact, design, layer(1), large = true)
            val cover = summary.songs.firstOrNull()?.track?.artwork
            if (cover != null) RecapArtwork(cover, if (compact) 90.dp else design.imageSize, design, accent, layer(2))
            StoryStats(
                listOf("${summary.history.size}" to "Plays", "${summary.songs.size}" to "Songs", "${summary.repeatPlays}" to "Repeats"),
                tone, accent, design, layer,
            )
        }
        1 -> {
            summary.songs.firstOrNull()?.let { top ->
                if (top.track.artwork != null) RecapArtwork(top.track.artwork,
                    if (compact) 84.dp else design.imageSize, design, accent, layer(1))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BigRecapText(top.track.title, compact, design, layer(2))
                    Text(top.track.artist, layer(3), textAlign = TextAlign.Center)
                }
                StoryLabel(playCount(top.plays), tone, accent, design, layer(4), leading = "×")
            }
            summary.songs.drop(1).take(2).forEachIndexed { slot, item ->
                RecapRank(slot + 2, item.track.title, playCount(item.plays), tone, accent, design, layer(5 + slot))
            }
        }
        2 -> {
            summary.artists.firstOrNull()?.let { BigRecapText(it.first, compact, design, layer(1)) }
                ?: Text("Artist names were unavailable for these listens.", layer(1), textAlign = TextAlign.Center)
            summary.artists.take(4).forEachIndexed { slot, (artist, plays) ->
                RecapRank(slot + 1, artist, playCount(plays), tone, accent, design, layer(2 + slot))
            }
        }
        3 -> {
            val best = summary.byDay.maxByOrNull { it.value }
            BigRecapText(best?.key?.dayOfWeek?.getDisplayName(DateTextStyle.FULL, Locale.getDefault())
                ?: "Quiet week", compact, design, layer(1))
            if (best != null) Text("${listeningDuration(best.value)} on your busiest day.",
                layer(2), textAlign = TextAlign.Center)
            RecapWeekChart(week, summary.byDay, tone, accent, design, layer(3))
        }
        4 -> {
            val (animal, why) = summary.animal
            RecapAnimalArt(animal, accent, tone, design, layer(1).size(if (compact) 90.dp else 194.dp))
            BigRecapText(animal, compact, design, layer(2))
            Text(why, layer(3).widthIn(max = 390.dp), textAlign = TextAlign.Center)
        }
        else -> {
            val age = listeningAge(summary.songs, years, week.monday.plusDays(6).year)
            if (age == null) BigRecapText("Music through time", compact, design, layer(1))
            else Box(layer(1).clip(RoundedCornerShape(design.corner)).background(accent)
                .padding(horizontal = 32.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
                Text(age.toString(), color = tone, fontWeight = design.weight, fontFamily = design.display,
                    fontSize = (if (compact) 58 else 106).sp, lineHeight = (if (compact) 64 else 108).sp)
            }
            Column(layer(2).widthIn(max = 400.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (age != null) Text("Based on release years for ${years.size} of your top songs.", textAlign = TextAlign.Center)
                else if (loading) Text("Looking up release years…")
                else if (!canLoadYears) Text("Aura couldn’t verify release years for these recordings.", textAlign = TextAlign.Center)
                Text("Aura starts at 18 and adds how long ago your typical song came out, weighted by listening time.",
                    Modifier.padding(top = 10.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            }
            if (canLoadYears) Button(onClick = onLoadYears, modifier = layer(3), shape = RoundedCornerShape(design.corner),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = tone)) {
                Text("Calculate listening age")
            }
        }
    }
}

@Composable
private fun StoryLabel(
    label: String, tone: Color, accent: Color, design: RecapDesign, modifier: Modifier, leading: String? = null,
) {
    val shape = RoundedCornerShape(design.corner)
    val badge = if (design.pulse) modifier.clip(shape).background(accent)
        else modifier.border(1.dp, accent.copy(.75f), shape)
    Row(badge.padding(horizontal = 15.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val ink = if (design.pulse) tone else accent
        if (leading != null) Text(leading, color = ink, fontWeight = FontWeight.Black)
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold,
            letterSpacing = if (design.classic) .35.sp else .12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun BigRecapText(
    text: String, compact: Boolean, design: RecapDesign, modifier: Modifier = Modifier, large: Boolean = false,
) {
    val size = when { compact -> 29; large -> 58; else -> 44 }
    Text(text, modifier, color = design.ink, textAlign = TextAlign.Center, fontSize = size.sp,
        lineHeight = (size + 4).sp, fontWeight = design.weight, fontFamily = design.display, maxLines = 3,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

@Composable
private fun RecapArtwork(art: String, size: Dp, design: RecapDesign, accent: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(design.corner)
    Box(modifier.padding(if (design.pulse) 8.dp else 3.dp), contentAlignment = Alignment.Center) {
        if (design.pulse) Box(Modifier.size(size).graphicsLayer { rotationZ = 7f }.background(accent, shape))
        else if (design.classic) Box(Modifier.size(size + 8.dp).border(1.dp, accent, shape))
        Box(Modifier.clip(shape).border(1.dp, accent.copy(.45f), shape)) {
            Artwork(art, size, radius = design.corner)
        }
    }
}

@Composable
private fun StoryStats(
    entries: List<Pair<String, String>>, tone: Color, accent: Color, design: RecapDesign, layer: (Int) -> Modifier,
) {
    Row(Modifier.widthIn(max = 436.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        entries.forEachIndexed { index, (value, label) ->
            val tile = if (design.pulse) lerp(accent, Color(0xfff3bdff), index * .21f)
                else lerp(tone, accent, if (design.classic) .12f else .20f)
            Column(Modifier.weight(1f).then(layer(3 + index)).background(tile, RoundedCornerShape(design.corner)).padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, color = if (design.pulse) tone else design.ink, fontFamily = design.display,
                    fontWeight = design.weight, fontSize = 24.sp)
                Text(label, color = if (design.pulse) tone else design.ink, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun RecapRank(
    index: Int, label: String, detail: String, tone: Color, accent: Color, design: RecapDesign, modifier: Modifier,
) {
    val surface = if (design.pulse) lerp(tone, accent, .24f) else lerp(tone, accent, .12f)
    Row(modifier.widthIn(max = 440.dp).fillMaxWidth().background(surface, RoundedCornerShape(design.corner))
        .padding(horizontal = 13.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(index.toString(), color = accent, fontWeight = FontWeight.Black, fontFamily = design.display)
        SingleLineLabel(label, Modifier.weight(1f), color = design.ink, fontWeight = FontWeight.Bold)
        Text(detail, color = design.ink, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun RecapWeekChart(
    week: ListeningWeek, times: Map<LocalDate, Long>, tone: Color, accent: Color, design: RecapDesign, modifier: Modifier,
) {
    val vals = List(7) { offset -> times[week.monday.plusDays(offset.toLong())] ?: 0L }
    val largest = (vals.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val label = vals.mapIndexed { index, millis ->
        "${week.monday.plusDays(index.toLong()).dayOfWeek}: ${listeningDuration(millis)}"
    }.joinToString(", ")
    Column(modifier.widthIn(max = 470.dp).fillMaxWidth().background(lerp(tone, accent, .12f),
        RoundedCornerShape(design.corner)).padding(horizontal = 13.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Canvas(Modifier.fillMaxWidth().height(112.dp).semantics { contentDescription = label }) {
            val cell = size.width / 7
            vals.forEachIndexed { index, value ->
                val height = (size.height * (value.toFloat() / largest)).coerceAtLeast(4.dp.toPx())
                val tint = if (value == largest) accent else lerp(accent, tone, .26f)
                drawRoundRect(tint.copy(if (value == 0L) .46f else 1f),
                    topLeft = Offset(cell * index + cell * .15f, size.height - height),
                    size = Size(cell * .7f, height), cornerRadius = CornerRadius(9.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, style = MaterialTheme.typography.labelSmall) }
        }
    }
}
