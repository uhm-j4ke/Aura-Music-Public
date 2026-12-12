package dev.aura.music

import androidx.compose.material3.Typography
import dev.aura.music.data.*
import dev.aura.music.ui.*
import dev.aura.music.offline.OfflineState
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Collections
import java.util.IdentityHashMap

class BrowsingPerformanceTest {
    private class Reads<T>(val rows:List<T>):AbstractList<T>() {
        var reads=0L
        override val size get()=rows.size
        override fun get(index:Int):T {reads++;return rows[index]}
    }
    private fun entry(id:String,position:Int,playlist:String="p")=Entry(id="entry-$position",playlistId=playlist,position=position,trackId=id,title=id,artist="Artist")
    private fun legacyTracks(entries:List<Entry>,tracks:List<Track>)=entries.sortedBy{it.position}.mapNotNull {e->tracks.find{it.id==e.trackId}}
    private fun legacyCards(playlists:List<Playlist>,entries:List<Entry>,tracks:List<Track>,backup:List<Track>) =
        listOf(LibraryCard(OFFLINE_BACKUP_ID,"Offline Backup","${backup.size} songs · ready offline",backup.firstOrNull()?.artwork))+
        playlists.sortedBy{if(it.id==LIKED_PLAYLIST_ID)0 else 1}.map {p->
            val songs=entries.filter{it.playlistId==p.id}
            LibraryCard(p.id,p.title,"${songs.count{it.trackId!=null}} songs",p.artwork ?: songs.firstNotNullOfOrNull{e->tracks.find{it.id==e.trackId}?.artwork},p.id==LIKED_PLAYLIST_ID)
        }
    @Test fun indexedPlaylistPreservesStableOrderRepeatedRecordingsAndMissingEntries() {
        val a=Track("a","First","Artist",artwork="cover-a");val rows=listOf(a,Track("a","Later duplicate","Artist"),Track("b","B","Artist"))
        val entries=listOf(entry("b",7),entry("a",2),entry("missing",3),entry("a",2).copy(id="second-entry"),entry("none",4).copy(trackId=null))
        assertEquals(legacyTracks(entries,rows),orderedPlaylistTracks(entries,rows))
        assertEquals(listOf(a,a,rows.last()),orderedPlaylistTracks(entries,rows))
    }
    @Test fun largeLibraryPerformsOneTrackScanRatherThanRepeatedFullLibrarySearches() {
        val tracks=(0 until 12000).map{Track("t$it","Song $it","Artist",artwork="cover-$it")}
        val entries=(0 until 2400).map{entry("t${9000+it}",2400-it)}
        val unused=Reads(tracks);assertTrue(orderedPlaylistTracks(emptyList(),unused).isEmpty());assertEquals(0L,unused.reads)
        val before=Reads(tracks);val after=Reads(tracks)
        assertEquals(legacyTracks(entries,before),orderedPlaylistTracks(entries,after))
        assertTrue(before.reads>20_000_000);assertEquals(tracks.size.toLong(),after.reads)
        val playlists=(0 until 50).map{Playlist(id="p$it",title="Playlist$it")}
        val grouped=entries.mapIndexed{i,e->e.copy(playlistId="p${i%50}")}
        val oldEntries=Reads(grouped);val newEntries=Reads(grouped)
        assertEquals(legacyCards(playlists,oldEntries,tracks,emptyList()),libraryCards(playlists,newEntries,tracks,emptyList()))
        assertEquals((entries.size*playlists.size).toLong(),oldEntries.reads);assertEquals(entries.size.toLong(),newEntries.reads)
        println("AURA_PERF playlist track-reads baseline=${before.reads} indexed=${after.reads}; library entry-reads baseline=${oldEntries.reads} indexed=${newEntries.reads}")
        // Host-only CPU evidence. Android's compile classpath deliberately omits java.management.
        val cpuReader:(()->Long)?=runCatching {
            val factory=Class.forName("java.lang.management.ManagementFactory")
            val bean=factory.getMethod("getThreadMXBean").invoke(null)
            val api=Class.forName("java.lang.management.ThreadMXBean")
            val method=api.getMethod("getCurrentThreadCpuTime")
            val reader:()->Long={method.invoke(bean) as Long}
            reader.takeIf{it()>=0}
        }.getOrNull()
        fun measure(action:()->Any):Pair<Long,Long> {
            val wall=System.nanoTime();val start=cpuReader?.invoke();action()
            return (System.nanoTime()-wall) to (if(start!=null)cpuReader!!()-start else -1L)
        }
        repeat(3){legacyTracks(entries,tracks);orderedPlaylistTracks(entries,tracks)}
        repeat(7){n->
            val a=measure{legacyTracks(entries,tracks)};val b=measure{orderedPlaylistTracks(entries,tracks)}
            println("AURA_PERF_JVM sample=$n baseline-wall-ns=${a.first} indexed-wall-ns=${b.first} baseline-thread-cpu-ns=${a.second} indexed-thread-cpu-ns=${b.second}")
        }
    }
    @Test fun reusableTypographyHasIdenticalStylesWithoutRebuildingOnEachTick() {
        val old=Collections.newSetFromMap(IdentityHashMap<Typography,Boolean>());val current=Collections.newSetFromMap(IdentityHashMap<Typography,Boolean>())
        repeat(1000){old.add(buildUniqueTypography(Typography()));current.add(uniqueTypography())}
        assertEquals(buildUniqueTypography(Typography()),uniqueTypography());assertEquals(1000,old.size);assertEquals(1,current.size)
        println("AURA_PERF typography calls=1000 baseline-objects=${old.size} cached-objects=${current.size}")
    }
    @Test fun rowAndArtworkSelectorsIgnoreUnrelatedProgressAndRetainRealCompletionAndRemoval()=runBlocking {
        val states=listOf(emptyList(),listOf(OfflineState("other","Downloading",10f)),listOf(OfflineState("other","Downloading",80f)),
            listOf(OfflineState("wanted","Downloading",50f)),listOf(OfflineState("wanted","Downloaded")),listOf(OfflineState("wanted","Removing")))
        assertEquals(listOf(false,true,false),downloadedRowFlow(states.asFlow(),"wanted").toList())
        val url="https://lh3.googleusercontent.com/a=w60-h60";val key="https://lh3.googleusercontent.com/a=w640-h640"
        val maps=listOf(emptyMap(),mapOf("other" to "file://other1"),mapOf("other" to "file://other2"),mapOf(key to "file://wanted"),emptyMap())
        assertEquals(listOf(url,"file://wanted",url),savedArtworkFlow(maps.asFlow(),url).toList())
    }
}
