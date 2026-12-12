package dev.aura.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.aura.music.ui.playerLook
import org.junit.Assert.*
import org.junit.Test

class PlayerLookTest {
    @Test
    fun whiteArtworkGetsBlackText() {
        assertEquals(Color.Black, playerLook(Color.White).foreground)
    }

    @Test
    fun blackArtworkGetsWhiteText() {
        assertEquals(Color.White, playerLook(Color.Black).foreground)
    }

    @Test
    fun selectedTextMaintainsContrastAcrossArtworkColors() {
        listOf(0xFFE9E5DC, 0xFF3D2928, 0xFF888888, 0xFF182D43, 0xFFE8B6BF, 0xFFFFE350, 0xFF398579)
            .forEach { argb ->
                val look = playerLook(Color(argb))
                val a = look.background.luminance()
                val b = look.foreground.luminance()
                assertTrue(
                    "Insufficient contrast for $argb",
                    (maxOf(a, b) + .05f) / (minOf(a, b) + .05f) >= 4.5f,
                )
            }
    }
}
