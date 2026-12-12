package dev.aura.music.ui

import dev.aura.music.data.*

internal const val LIBRARY_PINS = LIBRARY_PIN_SETTING

internal enum class LibrarySort(val label: String) {
    Recent("Library order"), Title("Title A–Z"), ReverseTitle("Title Z–A");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.name == value } ?: Recent
    }
}

internal fun libraryPins(value: String?): Set<String> =
    value.orEmpty().lineSequence().filter(String::isNotBlank).toSet()

internal fun sortLibraryCards(cards: List<LibraryCard>, sort: LibrarySort): List<LibraryCard> {
    val sorted = when (sort) {
        LibrarySort.Recent -> cards
        LibrarySort.Title -> cards.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        LibrarySort.ReverseTitle -> cards.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER.reversed()) { it.title })
    }
    return sorted.sortedByDescending { it.pinned }
}

internal fun sortLocalTracks(tracks: List<Track>, sort: LibrarySort): List<Track> = when (sort) {
    LibrarySort.Recent -> tracks
    LibrarySort.Title -> tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    LibrarySort.ReverseTitle -> tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER.reversed()) { it.title })
}

/** The old find() joins chose the first track for an ID; retain that even for malformed input. */
internal fun firstTracksById(tracks:List<Track>):Map<String,Track> = buildMap {
    tracks.forEach {if(!containsKey(it.id))put(it.id,it)}
}
internal fun orderedPlaylistTracks(entries:List<Entry>,tracks:List<Track>):List<Track> {
    if(entries.isEmpty() || tracks.isEmpty())return emptyList()
    return orderedPlayableEntries(entries, firstTracksById(tracks)).map { it.second }
}

internal fun orderedPlayableEntries(entries: List<Entry>, tracks: Map<String, Track>): List<Pair<String, Track>> =
    entries.sortedBy { it.position }.mapNotNull { entry ->
        entry.trackId?.let(tracks::get)?.let { entry.id to it }
    }
internal fun libraryCards(playlists:List<Playlist>,entries:List<Entry>,tracks:List<Track>,backup:List<Track>,
    pinned: Set<String> = emptySet()):List<LibraryCard> {
    val byPlaylist=entries.groupBy{it.playlistId};val byTrack=firstTracksById(tracks)
    return listOf(LibraryCard(OFFLINE_BACKUP_ID,"Offline Backup","${backup.size} songs · ready offline",backup.firstOrNull()?.artwork))+
        playlists.sortedBy{if(it.id==LIKED_PLAYLIST_ID)0 else 1}.map {p->
            val songs=byPlaylist[p.id].orEmpty()
            val cover=p.artwork ?: songs.firstNotNullOfOrNull {e->e.trackId?.let(byTrack::get)?.artwork}
            val liked = p.id == LIKED_PLAYLIST_ID
            LibraryCard(p.id,p.title,"${songs.count{it.trackId!=null}} songs",cover,liked,liked || p.id in pinned)
        }
}
