package dev.aura.music.auth

import android.content.Context
import android.webkit.CookieManager
import java.io.IOException
import java.net.URI
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.rukamori.archivetune.innertube.PlaybackAuthState
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.utils.hasCompleteYouTubeLoginCookies
import moe.rukamori.archivetune.utils.potoken.BotGuardTokenGenerator
import moe.rukamori.archivetune.utils.potoken.VerificationStageException
import org.json.JSONObject

object AccountSessionRules {
    fun isYouTubePage(url: String): Boolean = runCatching {
        val u = URI(url)
        u.scheme == "https" &&
            u.userInfo == null &&
            u.port == -1 &&
            u.host in setOf("youtube.com", "www.youtube.com", "music.youtube.com", "m.youtube.com")
    }
        .getOrDefault(false)

    fun allowedLoginPage(url: String): Boolean =
        isYouTubePage(url) ||
            runCatching {
                    val u = URI(url)
                    u.scheme == "https" &&
                        u.userInfo == null &&
                        u.port == -1 &&
                        u.host in
                            setOf(
                                "accounts.google.com",
                                "myaccount.google.com",
                                "consent.google.com",
                                "consent.youtube.com",
                                // Google transfers its signed-in session through this exact host.
                                "accounts.youtube.com",
                            )
                }
                .getOrDefault(false)

    fun mergeCookies(values: List<String>): String =
        values
            .flatMap { it.split(';') }
            .map { it.trim() }
            .filter { it.contains('=') }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
            .entries
            .joinToString("; ") { "${it.key}=${it.value}" }
}

data class YouTubeAccount(
    val connected: Boolean = false,
    val name: String = "",
    val email: String = "",
)

/**
 * Secrets stay encrypted on this device. Per-video tokens are kept only by the upstream in-memory
 * engine.
 */
class YouTubeSession(
    context: Context,
    private val diagnostics: dev.aura.music.diagnostics.PlaybackDiagnostics? = null,
) {
    private val vault = TokenVault(context, "youtube_session_encrypted")
    private val mutex = Mutex()
    private var state = PlaybackAuthState.EMPTY
    @Volatile private var revision = 0L
    internal val accountRevision: Long get() = revision
    val account = MutableStateFlow(YouTubeAccount())
    val notice = MutableStateFlow<String?>(null)

    init {
        BotGuardTokenGenerator.initialize(context)
        runCatching {
            vault.get("session")?.let { raw ->
                val j = JSONObject(raw)
                val restored =
                    PlaybackAuthState(
                            cookie = j.getString("cookie"),
                            visitorData = j.optString("visitor").ifBlank { null },
                            dataSyncId = j.getString("sync"),
                        )
                        .normalized()
                if (
                    hasCompleteYouTubeLoginCookies(restored.cookie.orEmpty()) &&
                        restored.hasPlaybackLoginContext
                ) {
                    state = restored
                    account.value = YouTubeAccount(true, j.optString("name"), j.optString("email"))
                }
            }
        }
        YouTube.authState = state
        YouTube.useLoginForBrowse = state.hasPlaybackLoginContext
    }

    suspend fun connect(cookie: String, visitor: String?, sync: String?) =
        withContext(Dispatchers.IO) {
            withLoginDeadline {
                mutex.withLock {
                    require(hasCompleteYouTubeLoginCookies(cookie)) {
                        "Google sign-in is not complete yet. Finish signing in, return to YouTube Music, then retry."
                    }
                    val before = state
                    try {
                        val candidate =
                            PlaybackAuthState(
                                    cookie = cookie,
                                    visitorData = visitor,
                                    dataSyncId = sync,
                                )
                                .normalized()
                        YouTube.authState = candidate.copy(dataSyncId = null)
                        val info = YouTube.accountInfo().getOrThrow()
                        val networkSync =
                            YouTube.accountDataSyncId().getOrNull()?.takeIf { it.isNotBlank() }
                        val resolved =
                            candidate
                                .copy(
                                    dataSyncId = networkSync ?: candidate.dataSyncId,
                                    visitorData =
                                        candidate.visitorData ?: YouTube.visitorData().getOrNull(),
                                )
                                .normalized()
                        if (!resolved.hasPlaybackLoginContext)
                            throw IOException(
                                "Sign-in succeeded, but YouTube did not supply the playback session. Return to YouTube Music and retry."
                            )
                        BotGuardTokenGenerator.invalidateAll()
                        currentCoroutineContext().ensureActive()
                        vault.put(
                            "session",
                            JSONObject()
                                .put("cookie", resolved.cookie)
                                .put("visitor", resolved.visitorData.orEmpty())
                                .put("sync", resolved.dataSyncId)
                                .put("name", info.name)
                                .put("email", info.email.orEmpty())
                                .toString(),
                        )
                        state = resolved
                        revision++
                        YouTube.authState = resolved
                        YouTube.useLoginForBrowse = true
                        account.value = YouTubeAccount(true, info.name, info.email.orEmpty())
                        notice.value = null
                    } catch (e: Exception) {
                        YouTube.authState = before
                        YouTube.useLoginForBrowse = before.hasPlaybackLoginContext
                        throw e
                    }
                }
            }
        }

    suspend fun disconnect() =
        withContext(Dispatchers.Main.immediate) {
            mutex.withLock {
                revision++
                state = PlaybackAuthState.EMPTY
                YouTube.authState = state
                YouTube.useLoginForBrowse = state.hasPlaybackLoginContext
                vault.clear()
                account.value = YouTubeAccount()
                notice.value = null
                BotGuardTokenGenerator.invalidateAll()
                suspendCancellableCoroutine<Unit> { continuation ->
                    CookieManager.getInstance().removeAllCookies {
                        CookieManager.getInstance().flush()
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                }
            }
        }

    /**
     * Mint a token against the exact captured account/visitor session, never a previous account.
     */
    suspend fun playbackAuth(videoId: String): PlaybackAuthState {
        val snapshot = mutex.withLock {
            if (state.visitorData.isNullOrBlank()) {
                val visitor = YouTube.visitorData().getOrNull()
                if (!visitor.isNullOrBlank()) {
                    state = state.copy(visitorData = visitor)
                    YouTube.authState = state
                    YouTube.useLoginForBrowse = state.hasPlaybackLoginContext
                }
            }
            revision to state
        }
        val base = snapshot.second
        val sessionId =
            base.sessionId
                ?: throw IOException(
                    "YouTube did not provide a visitor session. Connect or reconnect YouTube Music in Settings."
                )
        val tokens =
            try {
                BotGuardTokenGenerator.mintRequiredToken(videoId, sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val stageFailure = e as? VerificationStageException
                val cause = (stageFailure?.cause as? Exception) ?: e
                notice.value = playbackVerificationNotice(cause)
                val category =
                    when {
                        cause is java.io.FileNotFoundException ->
                            dev.aura.music.diagnostics.PlaybackFailure.TOKEN_ASSET
                        cause is moe.rukamori.archivetune.utils.potoken.BrokenWebViewException ->
                            dev.aura.music.diagnostics.PlaybackFailure.TOKEN_WEBVIEW
                        cause is java.net.SocketTimeoutException ->
                            dev.aura.music.diagnostics.PlaybackFailure.TIMEOUT
                        cause.message?.startsWith("Attestation page") == true ->
                            dev.aura.music.diagnostics.PlaybackFailure.TOKEN_CHALLENGE
                        else -> dev.aura.music.diagnostics.PlaybackFailure.TOKEN_ENGINE
                    }
                val status =
                    Regex("^BotGuard HTTP ([0-9]{3})$")
                        .matchEntire(cause.message.orEmpty())
                        ?.groupValues
                        ?.get(1)
                        ?.toIntOrNull()
                diagnostics?.record(
                    dev.aura.music.diagnostics.PlaybackEvent.TOKEN_UNAVAILABLE,
                    videoId,
                    category,
                    status,
                    verificationStage = stageFailure?.stage,
                )
                null
            }
        mutex.withLock {
            if (snapshot.first != revision)
                throw IOException("The YouTube account changed. Please retry playback.")
        }
        if (tokens == null) {
            return base
        }
        notice.value = null
        return base.copy(
            webClientPoTokenEnabled = true,
            poTokenGvs = tokens.playerToken,
            poTokenGvsVideoId = videoId,
            poTokenGvsSession = tokens.sessionToken,
            poTokenPlayer = tokens.playerToken,
            poTokenPlayerVideoId = videoId,
            poTokenSubs = tokens.playerToken,
            poTokenSubsVideoId = videoId,
        )
    }

    suspend fun invalidatePlaybackTokens() {
        BotGuardTokenGenerator.invalidateAll()
    }

    fun reportAccessFailure() {
        if (account.value.connected && notice.value == null)
            notice.value =
                "YouTube rejected this playback session or recording. Reconnect your account if this happens on every song."
    }
}
