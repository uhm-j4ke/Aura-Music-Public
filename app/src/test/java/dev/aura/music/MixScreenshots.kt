package dev.aura.music

import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.analytics.*
import dev.aura.music.data.Track
import dev.aura.music.playback.*
import dev.aura.music.ui.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test

class MixScreenshots {
    @Composable private fun Theme(content: @Composable () -> Unit) {
        MaterialTheme(colorScheme = darkColorScheme()) {
            CompositionLocalProvider(LocalInterfaceMotion provides false, LocalPulseInterface provides true) { content() }
        }
    }
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, appCompatEnabled = false)

    @Test fun transitions() {
        val songs = listOf("Afterglow", "Blue Hour", "Sunroom", "Everything in Bloom").mapIndexed { i, title ->
            "$i" to Track("$i", title, "Mira Vale", duration = 210000L)
        }
        paparazzi.snapshot("mix-editor") {
            Theme {
                Surface {
                    TransitionEditor(songs, PlaylistMix(enabled = true).edit("1", "2", MixTransition(4, FadeShape.Late)),
                        paused = false, onSave = {}, onClose = {}, onPlay = { _, _ -> })
                }
            }
        }
    }

    @Test fun bowerbird() {
        val zone = ZoneId.of("UTC")
        val week = ListeningWeek(LocalDate.of(2026, 11, 23))
        val history = List(10) { i ->
            Listen("$i", ListeningTrack("${i % 4}", "Song $i", "Mira Vale", "Sunroom", null),
                week.start(zone) + 42_000_000L + i * 250_000L, 180_000)
        }
        paparazzi.snapshot("bowerbird") {
            Theme {
                WeeklyRecap(summarizeListening(history, zone), week, emptyMap(), yearsLoading = false,
                    canLoadYears = false, onLoadYears = {}, onClose = {}, initialPage = 4)
            }
        }
    }
}
