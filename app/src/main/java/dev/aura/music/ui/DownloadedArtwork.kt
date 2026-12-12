package dev.aura.music.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.AuraApp
import dev.aura.music.artwork.artworkAtSize

/** Catalogue refreshes may replace a Room thumbnail URL; saved artwork still wins offline. */
@Composable
internal fun downloadedArtwork(url:String?):String? {
    if(url==null || LocalArtworkPreview.current!=null)return url
    val app=LocalContext.current.applicationContext as? AuraApp ?: return url
    return key(app,url) {
        val selected=remember(app,url){savedArtworkFlow(app.graph.offline.artworks,url)}
        val saved by selected.collectAsStateWithLifecycle(initialValue=app.graph.offline.artworks.value[artworkAtSize(url,640)] ?: url)
        saved
    }
}
