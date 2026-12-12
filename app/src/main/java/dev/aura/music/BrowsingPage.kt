package dev.aura.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.aura.music.data.Track
import dev.aura.music.provider.ArtistProfile
import dev.aura.music.provider.CatalogueItem
import dev.aura.music.provider.Shelf
import kotlinx.coroutines.Job

internal sealed class BrowsingPage {
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    var job: Job? = null

    class Collection(val item: CatalogueItem) : BrowsingPage() {
        var shelves by mutableStateOf<List<Shelf>>(emptyList())
    }

    class Artist(val item: CatalogueItem? = null, val track: Track? = null) : BrowsingPage() {
        var profile by mutableStateOf<ArtistProfile?>(null)
        var choices by mutableStateOf<List<CatalogueItem>>(emptyList())
        var expanded by mutableStateOf<Shelf?>(null)
        var sectionLoading by mutableStateOf(false)
        var sectionError by mutableStateOf<String?>(null)
    }
}
