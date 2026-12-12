package dev.aura.music.playback

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiException
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiFailureKind

internal const val EXPERIMENTAL_PLAYBACK_FIRST = "experimentalPlaybackFirst"

internal enum class PlaybackEngine {
    ArchiveTune, Experimental;

    val alternate: PlaybackEngine get() = if (this == ArchiveTune) Experimental else ArchiveTune
}

/** Keeps a verified source's engine tied to its queue entry through seeking and reopening. */
internal class PlaybackEngineOrder {
    data class Route(val engine: PlaybackEngine, val usedBackup: Boolean = false)
    private data class Binding(val recording: String, val account: String, val route: Route)
    private var queueEntries: Set<String> = emptySet()
    private val bindings = mutableMapOf<String, Binding>()

    @Synchronized
    fun keepQueueEntries(entries: Set<String>) {
        queueEntries = entries
        bindings.keys.retainAll(entries)
    }

    @Synchronized
    fun route(entry: String?, recording: String, account: String): Route? =
        entry?.let(bindings::get)?.takeIf { it.recording == recording && it.account == account }?.route

    @Synchronized
    fun bind(entry: String?, recording: String, account: String, route: Route) {
        if (entry != null && entry in queueEntries) bindings[entry] = Binding(recording, account, route)
    }

    @Synchronized
    fun switchToBackup(entry: String, recording: String, account: String): Boolean {
        val current = route(entry, recording, account) ?: return false
        if (current.usedBackup) return false
        bind(entry, recording, account, Route(current.engine.alternate, usedBackup = true))
        return true
    }

    @Synchronized
    fun clear() { bindings.clear() }
}

internal fun canOpenWithBackup(error: Exception): Boolean = when (error) {
    is RejectedAudioStream -> (error.status == 403 && (error.byteOffset ?: 0) > 0) ||
        error.status in setOf(404, 410, 416) || error.status in 500..599
    is YoutubeiException -> when (error.kind) {
        YoutubeiFailureKind.LOGIN_REQUIRED, YoutubeiFailureKind.UNAVAILABLE, YoutubeiFailureKind.PO_TOKEN -> false
        YoutubeiFailureKind.NO_FORMAT, YoutubeiFailureKind.DECIPHER, YoutubeiFailureKind.INVALID_RESPONSE ->
            error.httpStatus?.let { it in 500..599 } ?: true
        else -> error.httpStatus?.let { it in 500..599 } == true
    }
    else -> false
}

internal suspend fun openWithPlaybackOrder(
    primary: PlaybackEngineOrder.Route,
    canSwitch: () -> Boolean,
    reportSwitch: () -> Unit,
    open: suspend (PlaybackEngine) -> ResolvedPlaybackSource,
): Pair<ResolvedPlaybackSource, PlaybackEngineOrder.Route> {
    try {
        return open(primary.engine) to primary
    } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        if (primary.usedBackup || !canOpenWithBackup(failure) || !canSwitch()) throw failure
        reportSwitch()
        val backup = PlaybackEngineOrder.Route(primary.engine.alternate, usedBackup = true)
        return open(backup.engine) to backup
    }
}
