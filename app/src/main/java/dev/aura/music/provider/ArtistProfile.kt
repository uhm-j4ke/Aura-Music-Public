package dev.aura.music.provider

import moe.rukamori.archivetune.innertube.models.BrowseEndpoint

data class ArtistCredit(val id: String?, val name: String)
data class ArtistShelf(val title: String, val items: List<CatalogueItem>, val more: BrowseEndpoint? = null)
data class ArtistProfile(
    val id: String,
    val name: String,
    val photo: String?,
    val description: String?,
    val monthlyListeners: String?,
    val shelves: List<ArtistShelf>,
    val attribution: String = "YouTube Music",
)
