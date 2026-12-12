package dev.aura.music.search

import dev.aura.music.data.Playlist
import dev.aura.music.data.Track
import dev.aura.music.provider.CatalogueItem
import java.text.Normalizer
import kotlinx.coroutines.*

private val combiningMarks = Regex("\\p{M}+")
private val wordSeparators = Regex("[^\\p{L}\\p{N}]+")

internal const val RECENT_SEARCHES = "recentSearches"

internal fun recentSearches(stored: String?): List<String> =
    stored.orEmpty().lineSequence().filter(String::isNotBlank).distinct().toList()

internal fun addRecentSearch(stored: String?, query: String): String =
    (listOf(query.lineSequence().joinToString(" ").trim()) + recentSearches(stored))
        .filter(String::isNotBlank).distinct().take(8).joinToString("\n")

internal fun removeRecentSearch(stored: String?, query: String): String =
    recentSearches(stored).filterNot { it == query }.joinToString("\n")

internal fun searchWords(value: String): List<String> = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(combiningMarks, "").lowercase().split(wordSeparators).filter { it.isNotEmpty() }

internal fun prefixMatch(query: String, text: String): Boolean = prefixMatch(searchWords(query), text)

internal fun prefixMatch(wanted: List<String>, text: String): Boolean {
    if (wanted.isEmpty()) return false
    val words = searchWords(text).toMutableList()
    for(word in wanted) {
        val index=words.indexOfFirst{it.startsWith(word)}
        if(index<0)return false
        words.removeAt(index)
    }
    return true
}
internal fun rankSearch(query: String, items: List<CatalogueItem>): List<CatalogueItem> {
    val words = searchWords(query)
    val needle = words.joinToString(" ")
    val buckets = List(4) { ArrayList<CatalogueItem>() }
    items.distinctBy { it.kind to it.id }.forEach { item ->
        val title = searchWords(item.title).joinToString(" ")
        val score = when {
            title == needle -> 0
            title.startsWith(needle) -> 1
            prefixMatch(words, "${item.title} ${item.subtitle}") -> 2
            else -> 3
        }
        buckets[score].add(item)
    }
    return buckets.flatten()
}

internal const val ON_DEVICE_SEARCH = "On this device"
private val localAudioSchemes = setOf("content", "file")

internal fun searchOnDevice(
    query: String,
    tracks: List<Track>,
    playlists: List<Playlist>,
    downloadedIds: Set<String>,
): List<CatalogueItem> {
    val words = searchWords(query)
    if (words.isEmpty()) return emptyList()
    val songs = tracks.asSequence()
        .filter { it.id in downloadedIds || it.source?.substringBefore(':') in localAudioSchemes }
        .filter { prefixMatch(words, "${it.title} ${it.artist} ${it.album}") }
        .map { CatalogueItem(it.id, it.title, it.artist, it.artwork, "Songs", it) }
        .toList()
    val saved = playlists.asSequence()
        .filter { prefixMatch(words, it.title) }
        .map { CatalogueItem(it.id, it.title, "Saved playlist", it.artwork, "Playlists") }
        .toList()
    return rankSearch(query, songs + saved).take(200)
}

/** Bounded prefix completion uses genuine provider suggestions, never manufactured recordings. */
internal suspend fun partialCatalogueSearch(
    query: String, kind: String,
    fetch: suspend (String, String) -> List<CatalogueItem>,
    suggestions: suspend (String) -> List<String>,
    onDirect: suspend (List<CatalogueItem>) -> Unit = {},
    onSuggestions: (suspend (List<String>) -> Unit)? = null,
    expandQuery: Boolean = true,
): List<CatalogueItem> = coroutineScope {
    if (!expandQuery) {
        val found = fetch(query, kind)
        if (found.isNotEmpty()) onDirect(found)
        return@coroutineScope rankSearch(query, found)
    }
    val direct=async {runCatchingCancellable {fetch(query,kind)}}
    val hints = async {
        val options = withTimeoutOrNull(5000) {
            runCatchingCancellable { suggestions(query) }.getOrDefault(emptyList())
        }.orEmpty()
        if (options.isNotEmpty()) onSuggestions?.invoke(options)
        options
    }
    val first=direct.await();val found=first.getOrDefault(emptyList())
    if (found.isNotEmpty()) onDirect(found)
    val words = searchWords(query)
    val matches = found.count { prefixMatch(words, "${it.title} ${it.subtitle}") }
    val completions = if (matches < 5) {
        hints.await().asSequence().filter { it.trim() != query.trim() && prefixMatch(words, it) }
            .distinct().take(2).toList()
    } else {
        if (onSuggestions == null) hints.cancel()
        emptyList()
    }
    val extra=completions.map{completion->async {withTimeoutOrNull(8000) {
        runCatchingCancellable {fetch(completion,kind)}.getOrDefault(emptyList())}.orEmpty()}}
        .flatMap{it.await()}
    val result=rankSearch(query,found+extra)
    if(result.isEmpty() && first.isFailure)throw first.exceptionOrNull()!!
    result
}
private suspend fun <T> runCatchingCancellable(block:suspend ()->T):Result<T> =
    try {Result.success(block())} catch(e:TimeoutCancellationException){Result.failure(e)} catch(cancel:CancellationException){throw cancel} catch(e:Exception){Result.failure(e)}
