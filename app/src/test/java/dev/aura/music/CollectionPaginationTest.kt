package dev.aura.music

import dev.aura.music.provider.collectCataloguePages
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CollectionPaginationTest {
    @Test fun everyPageIncludingRepeatedSongsRemainsReachable() = runBlocking {
        val result = collectCataloguePages(listOf(-1,-1), "0") { token ->
            val page = token.toInt()
            (page*100 until (page+1)*100).toList() to if (page == 23) null else (page+1).toString()
        }
        assertEquals(2402, result.size)
        assertEquals(listOf(-1,-1), result.take(2))
        assertEquals(2399, result.last())
    }
    @Test fun emptyIntermediatePageDoesNotHideFollowingSongs() = runBlocking {
        val result = collectCataloguePages(listOf(1), "empty") {
            if (it == "empty") emptyList<Int>() to "last" else listOf(2) to null
        }
        assertEquals(listOf(1,2), result)
    }
    @Test fun repeatedContinuationCannotBecomeSilentSuccess() = runBlocking {
        try {
            collectCataloguePages(listOf(1), "loop") { listOf(2) to "loop" }
            fail("Partial cyclic data was accepted")
        } catch (expected: IllegalStateException) { assertTrue(expected.message!!.contains("repeated")) }
    }
    @Test fun failedLaterPageDoesNotReturnTruncatedSuccess() = runBlocking {
        try {
            collectCataloguePages(listOf(1), "bad") { throw java.io.IOException("offline") }
            fail("Partial data was accepted")
        } catch (expected: java.io.IOException) { assertEquals("offline", expected.message) }
    }
}
