package dev.aura.music

import java.lang.reflect.InvocationTargetException
import org.junit.Assert.*
import org.junit.Test

class PlayerParserRegressionTest {
    @Test
    fun modernFixtureReproducesTheLegacyNewPipeSignatureFailure() {
        val source =
            javaClass.getResourceAsStream("/modern-player-shape.js")!!.bufferedReader().use {
                it.readText()
            }
        val parser =
            Class.forName("org.schabi.newpipe.extractor.services.youtube.YoutubeSignatureUtils")
        val method =
            parser.getDeclaredMethod("getDeobfuscationCode", String::class.java).apply {
                isAccessible = true
            }
        try {
            method.invoke(null, source)
            fail("This fixture should reproduce the parser path Aura is replacing")
        } catch (failure: InvocationTargetException) {
            assertEquals("Could not parse deobfuscation function", failure.cause?.message)
        }
    }
}
