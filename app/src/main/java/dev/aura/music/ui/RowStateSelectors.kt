package dev.aura.music.ui

import dev.aura.music.artwork.artworkAtSize
import dev.aura.music.offline.OfflineState
import kotlinx.coroutines.flow.*

/** Download progress elsewhere must not invalidate every visible thumbnail and row. */
internal fun savedArtworkFlow(artworks:Flow<Map<String,String>>,url:String):Flow<String> {
    val key=artworkAtSize(url,640)
    return artworks.map{it[key] ?: url}.distinctUntilChanged()
}
internal fun downloadedRowFlow(states:Flow<List<OfflineState>>,id:String):Flow<Boolean> =
    states.map {rows->rows.firstOrNull{it.id==id}?.status=="Downloaded"}.distinctUntilChanged()
