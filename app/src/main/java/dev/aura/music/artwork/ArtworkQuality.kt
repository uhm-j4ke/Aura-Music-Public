package dev.aura.music.artwork

import java.net.URI

private val sizedProfile=Regex("(?:w|h|s)\\d+")
private val sizeComponent=Regex("(^|-)([whs])\\d+")

/** Resize only documented public thumbnail hosts. Signed URLs and local artwork stay intact. */
fun artworkAtSize(value: String?, pixels: Int): String? {
    if (value.isNullOrBlank()) return value
    val uri = runCatching { URI(value) }.getOrNull() ?: return value
    if (uri.scheme != "https" || uri.userInfo != null || uri.query != null) return value
    val host = uri.host.orEmpty().lowercase()
    if (
        !(host == "lh3.googleusercontent.com" ||
            host == "yt3.googleusercontent.com" ||
            host == "yt3.ggpht.com" ||
            host == "lh3.ggpht.com")
    )
        return value
    val target =
        when {
            pixels <= 160 -> 160
            pixels <= 320 -> 320
            pixels <= 640 -> 640
            else -> 1280
        }
    val profile = value.substringAfterLast('=', "")
    if (!sizedProfile.containsMatchIn(profile) || profile.contains('/')) return value
    val resized =
        profile.replace(sizeComponent) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}$target"
        }
    return value.substringBeforeLast('=') + "=" + resized
}
