package dev.aura.music.provider

/** Preserve ordered entries (including repeated songs); never label a partial/cyclic result complete. */
internal suspend fun <T> collectCataloguePages(
    initial: List<T>, continuation: String?,
    nextPage: suspend (String) -> Pair<List<T>, String?>,
): List<T> {
    val all = initial.toMutableList()
    val seen = mutableSetOf<String>()
    var next = continuation
    while (next != null) {
        check(seen.add(next)) { "The collection returned a repeated page. Retry loading it." }
        val page = nextPage(next)
        all.addAll(page.first)
        next = page.second
    }
    return all
}
