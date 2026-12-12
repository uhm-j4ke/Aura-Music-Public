package dev.aura.music.lyrics

fun songLyricOffsetKey(id: String) = "lyricOffset.song.$id"

fun songLyricOffset(prefs: Map<String, String>, id: String?): Long =
    id?.let { prefs[songLyricOffsetKey(it)]?.toLongOrNull()?.coerceIn(-15000, 15000) } ?: 0

fun effectiveLyricOffset(prefs: Map<String, String>, id: String?): Long =
    (prefs["lyricOffset"]?.toLongOrNull()?.coerceIn(-15000, 15000) ?: 0) +
        songLyricOffset(prefs, id)
