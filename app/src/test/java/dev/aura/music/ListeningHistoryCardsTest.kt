package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.ui.listeningMixes
import org.junit.Assert.*
import org.junit.Test

class ListeningHistoryCardsTest {
    @Test fun cardsNeverInventSongsOrReplaceActualCoverArt() {
        assertTrue(listeningMixes(emptyList()).isEmpty())
        val heard=listOf(Track("a","A","Artist",artwork="https://covers.example/a.jpg"),
            Track("b","B","Artist"),Track("a","A","Artist"),Track("c","C","Artist"))
        val mixes=listeningMixes(heard)
        assertEquals(listOf("a","b","c"),mixes.first().tracks.map{it.id})
        assertEquals(listOf("c","b"),mixes.last().tracks.map{it.id})
        val originals=heard.distinctBy{it.id}.associateBy{it.id}
        assertTrue(mixes.all{mix->mix.tracks.distinctBy{it.id}.size==mix.tracks.size && mix.tracks.all{it==originals[it.id]}})
    }
}
