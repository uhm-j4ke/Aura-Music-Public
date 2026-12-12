package dev.aura.music.ui

import dev.aura.music.data.Track

internal data class ListeningMix(val title:String,val tracks:List<Track>)
/** These queues contain only real history entries. Nature art is decorative, never a replacement cover. */
internal fun listeningMixes(recent:List<Track>):List<ListeningMix> {
    val songs=recent.distinctBy{it.id}
    if(songs.isEmpty())return emptyList()
    return buildList {
        add(ListeningMix("Your rotation",songs.take(50)))
        if(songs.size>1)add(ListeningMix("Rediscover",songs.drop((songs.size/2).coerceAtLeast(1)).asReversed().take(50)))
    }
}
