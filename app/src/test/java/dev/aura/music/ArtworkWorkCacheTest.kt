package dev.aura.music

import dev.aura.music.artwork.SharedArtworkCache
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ArtworkWorkCacheTest {
    @Test fun simultaneousConsumersOfOneCoverLoadAndBlurOnlyOnce()=runBlocking {
        val cache=SharedArtworkCache<Any>(24);val ready=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        var loads=0;val pixels=Any()
        val jobs=(1..24).map{async(start=CoroutineStart.UNDISPATCHED){cache.get("same-cover"){
            loads++;ready.complete(Unit);release.await();pixels
        }}}
        ready.await();release.complete(Unit)
        jobs.awaitAll().forEach{assertSame(pixels,it)}
        assertEquals(1,loads);assertEquals(0,cache.loadingKeys)
        assertSame(pixels,cache.get("same-cover"){error("Cached cover must not load again")})
        println("AURA_PERF same-cover consumers=24 baseline-independent-loads=24 coalesced-loads=$loads")
    }
    @Test fun cancelledWaiterDoesNotCancelOwnerOrOtherKeys()=runBlocking {
        val cache=SharedArtworkCache<String>(2);val start=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        val owner=async(start=CoroutineStart.UNDISPATCHED){cache.get("a"){start.complete(Unit);release.await();"a-pixels"}}
        start.await()
        val waiter=async(start=CoroutineStart.UNDISPATCHED){cache.get("a"){error("Duplicate owner")}}
        waiter.cancelAndJoin()
        assertEquals("b-pixels",withTimeout(3000){cache.get("b"){"b-pixels"}})
        release.complete(Unit);assertEquals("a-pixels",owner.await());assertEquals(0,cache.loadingKeys)
    }
    @Test fun cancelledOwnerReleasesKeySoWaitingViewCanRetry()=runBlocking {
        val cache=SharedArtworkCache<String>(2);val start=CompletableDeferred<Unit>()
        val owner=async(start=CoroutineStart.UNDISPATCHED){cache.get("a"){start.complete(Unit);awaitCancellation()}}
        start.await()
        val next=async(start=CoroutineStart.UNDISPATCHED){cache.get("a"){"fresh-pixels"}}
        owner.cancelAndJoin()
        assertEquals("fresh-pixels",withTimeout(3000){next.await()});assertEquals(0,cache.loadingKeys)
    }
    @Test fun failuresDoNotPoisonRetriesAndCompletedCacheStaysBounded()=runBlocking {
        val cache=SharedArtworkCache<String>(2)
        try{cache.get("a"){throw IllegalStateException("controlled failure")};fail()}catch(_:IllegalStateException){}
        assertEquals(0,cache.loadingKeys);assertNull(cache.get("a"){null});assertEquals(0,cache.loadingKeys)
        assertEquals("a",cache.get("a"){"a"});cache.get("b"){"b"};assertEquals("a",cache.peek("a"));cache.get("c"){"c"}
        assertNull(cache.peek("b"));assertEquals("a",cache.peek("a"));assertEquals("c",cache.peek("c"))
    }
}
