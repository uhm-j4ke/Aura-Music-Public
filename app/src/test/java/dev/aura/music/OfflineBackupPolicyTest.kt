package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.offline.*
import dev.aura.music.ui.offlineBackupTracks
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class OfflineBackupPolicyTest {
    @Test fun settingsAllowOneToTenWithSafeDefaults() {
        assertEquals(3,SmartDownloadSettings.from(emptyMap()).listens)
        assertFalse(SmartDownloadSettings.from(emptyMap()).enabled)
        assertEquals(1,SmartDownloadSettings.from(mapOf("smartDownloadPlays" to "0")).listens)
        assertEquals(10,SmartDownloadSettings.from(mapOf("smartDownloadPlays" to "20")).listens)
    }
    @Test fun qualifiedListeningCountsTimeNotSeekingOrPauseAndOnlyOncePerCycle() {
        val t=QualifiedListenTracker()
        assertNull(t.advance("one","song",200000,0,true))
        for(i in 1..10)assertNull(t.advance("one","song",200000,i*1000L,true))
        assertNull(t.advance("one","song",200000,11000,false))
        assertNull(t.advance("one","song",200000,90000,false))
        assertNull(t.advance("one","song",200000,91000,true))
        var found:String?=null
        for(i in 1..30) t.advance("one","song",200000,91000+i*1000L,true)?.let{found=it}
        assertEquals("song",found)
        assertNull(t.advance("one","song",200000,200000,true))
        t.reset();assertNull(t.advance("one","song",10000,0,true))
        for(i in 1..4)assertNull(t.advance("one","song",10000,i*1000L,true))
        assertEquals("song",t.advance("one","song",10000,5000,false))
    }
    @Test fun manualAndCurrentDownloadsAreNeverBudgetVictimsAndReservationsAreCounted() {
        val items=listOf(SmartBudgetItem("manual",9000,0,0,false,true),
            SmartBudgetItem("playing",300,0,0,true,true),SmartBudgetItem("old",300,0,1,true,true),
            SmartBudgetItem("working",10,250,2,true,false))
        val plan=planSmartSpace("new",400,items,1000,"playing")
        assertTrue(plan.fits);assertEquals(listOf("old"),plan.evict)
        assertFalse(planSmartSpace("new",800,items,1000,"playing").fits)
        assertTrue(planSmartSpace("new",1001,items,1000,"playing").evict.isEmpty())
    }
    @Test fun ownershipCountsAndRemovalSurviveRestartWithoutReclaimingManualFiles() {
        val root=Files.createTempDirectory("smart-index").toFile()
        try {
            val first=SmartDownloadIndex(root)
            repeat(3){first.listened("a",it.toLong())}
            assertTrue(first.claim("a"));first.reserve("a",100)
            val restart=SmartDownloadIndex(root)
            assertEquals(3,restart.get("a").listens);assertTrue(restart.automatic("a"))
            restart.promote("a");assertFalse(restart.claim("a"));assertEquals(0L,restart.get("a").reserved)
            restart.userRemoved("a");assertEquals(0,restart.get("a").listens);assertTrue(restart.get("a").dormant)
            restart.listened("a",4);assertEquals(1,restart.get("a").listens);assertFalse(restart.get("a").dormant)
            assertEquals(DownloadOwnership.None,restart.get("legacy-unknown").ownership)
        } finally {root.deleteRecursively()}
    }
    @Test fun backupOnlyContainsVerifiedCompletedSongsAndNoDuplicates() {
        val tracks=listOf(Track("a","A","Artist"),Track("b","B","Artist"))
        val states=listOf(OfflineState("a","Downloaded"),OfflineState("b","Downloading",99f),OfflineState("lost","File missing"))
        assertEquals(listOf("a"),offlineBackupTracks(states,tracks+tracks).map{it.id})
    }

    @Test fun interfaceFallbackIsSavedIndependentlyOfPlayerLayout() {
        assertEquals(dev.aura.music.ui.InterfaceStyle.Pulse,dev.aura.music.ui.InterfaceStyle.from(null))
        assertEquals(dev.aura.music.ui.InterfaceStyle.Classic,dev.aura.music.ui.InterfaceStyle.from("Classic"))
        val p=dev.aura.music.ui.playerLayoutPreset(dev.aura.music.ui.PlayerLayout.Expressive)
        assertFalse(p.containsKey("interfaceStyle"))
    }
}
