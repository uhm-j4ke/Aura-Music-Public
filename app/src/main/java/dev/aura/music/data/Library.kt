package dev.aura.music.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.coroutines.flow.*

@Serializable
@Entity(tableName = "tracks")
data class Track(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val duration: Long = 0,
    val artwork: String? = null,
    val source: String? = null,
    val downloadAllowed: Boolean = false,
    val isrc: String? = null,
)

@Entity(tableName = "library")
data class SavedTrack(
    @PrimaryKey val trackId: String,
    val liked: Boolean = false,
    val playedAt: Long = 0,
)

@Serializable
@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val artwork: String? = null,
    val sourceLink: String? = null,
    val attribution: String? = null,
)

@Serializable
@Entity(
    tableName = "entries",
    indices = [Index("playlistId")],
    foreignKeys =
        [
            ForeignKey(
                entity = Playlist::class,
                parentColumns = ["id"],
                childColumns = ["playlistId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class Entry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val playlistId: String,
    val position: Int,
    val trackId: String? = null,
    val title: String,
    val artist: String,
    val album: String = "",
    val duration: Long = 0,
    val isrc: String? = null,
    val status: String = "Pending",
    val confidence: Double = 0.0,
)

@Entity(tableName = "snapshots") data class Snapshot(@PrimaryKey val id: Int = 1, val json: String)

const val LIKED_PLAYLIST_ID = "aura-liked-songs"

@Dao
interface LibraryDao {
    @Query("SELECT * FROM tracks") fun tracks(): Flow<List<Track>>

    @Query("SELECT * FROM tracks WHERE id = :id") suspend fun track(id: String): Track?

    @Upsert suspend fun putTracks(tracks: List<Track>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissingTracks(tracks: List<Track>)

    @Transaction
    suspend fun addSongToPlaylist(playlist:Playlist,track:Track):Boolean {
        if(findPlaylist(playlist.id)==null) throw IllegalStateException("This playlist no longer exists.")
        if(playlistEntries(playlist.id).any{it.trackId==track.id}) return false
        if(playlist.id==LIKED_PLAYLIST_ID) setLiked(track,true)
        else {
            putTracks(listOf(track))
            val position=(playlistEntries(playlist.id).maxOfOrNull{it.position} ?: -1)+1
            entries(listOf(Entry(playlistId=playlist.id,position=position,trackId=track.id,
                title=track.title,artist=track.artist,status="Matched")))
        }
        return true
    }

    @Query("SELECT * FROM library") fun saved(): Flow<List<SavedTrack>>

    @Query("SELECT * FROM library WHERE trackId = :id")
    suspend fun savedTrack(id: String): SavedTrack?

    @Upsert suspend fun save(track: SavedTrack)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSavedTrack(track: SavedTrack)

    @Query("UPDATE library SET playedAt = MAX(playedAt, :time) WHERE trackId = :id")
    suspend fun updatePlayedAt(id: String, time: Long)

    @Transaction
    suspend fun recordPlayedAt(id: String, time: Long) {
        insertSavedTrack(SavedTrack(id))
        updatePlayedAt(id, time)
    }

    @Query("SELECT * FROM playlists ORDER BY rowid DESC") fun playlists(): Flow<List<Playlist>>

    @Upsert suspend fun playlist(playlist: Playlist)

    @Query("DELETE FROM playlists WHERE id = :id") suspend fun deletePlaylist(id: String)

    @Query("SELECT * FROM entries ORDER BY position") fun entries(): Flow<List<Entry>>

    @Query("SELECT * FROM entries WHERE playlistId = :id ORDER BY position")
    suspend fun playlistEntries(id: String): List<Entry>

    @Upsert suspend fun entries(entries: List<Entry>)

    @Query("DELETE FROM entries WHERE id = :id") suspend fun removeEntry(id: String)

    @Upsert suspend fun snapshot(snapshot: Snapshot)

    @Query("SELECT * FROM snapshots WHERE id=1") suspend fun snapshot(): Snapshot?

    @Query("SELECT * FROM playlists WHERE id = :id") suspend fun findPlaylist(id: String): Playlist?

    @Query("SELECT * FROM library WHERE liked = 1") suspend fun likedRecords(): List<SavedTrack>

    @Query("DELETE FROM entries WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackEntries(playlistId: String, trackId: String)

    @Transaction
    suspend fun saveImportedPlaylist(playlist: Playlist, pending: List<Entry>) {
        playlist(playlist)
        entries(pending)
    }

    @Query("""
        UPDATE entries SET trackId = :trackId, status = :status, confidence = :confidence
        WHERE id = :id AND status = :previousStatus
    """)
    suspend fun updateImportMatch(
        id: String, previousStatus: String, trackId: String?, status: String, confidence: Double,
    ): Int

    @Transaction
    suspend fun savePlaylistWithTracks(
        playlist: Playlist,
        songs: List<Track>,
        preserveExistingTracks: Boolean = false,
    ): Boolean {
        if (findPlaylist(playlist.id) != null) return false
        require(songs.isNotEmpty()) { "The playlist contains no playable tracks." }
        if (preserveExistingTracks) insertMissingTracks(songs) else putTracks(songs)
        playlist(playlist)
        entries(songs.mapIndexed { index, t -> Entry(playlistId = playlist.id, position = index,
            trackId = t.id, title = t.title, artist = t.artist, album = t.album,
            duration = t.duration, status = "Matched") })
        return true
    }

    @Transaction
    suspend fun ensureLikedPlaylist() {
        if (findPlaylist(LIKED_PLAYLIST_ID) == null)
            playlist(Playlist(id = LIKED_PLAYLIST_ID, title = "Liked Songs"))
        val existing = playlistEntries(LIKED_PLAYLIST_ID)
        val missing =
            likedRecords().filter { saved -> existing.none { it.trackId == saved.trackId } }
        entries(
            missing
                .mapNotNull { saved -> track(saved.trackId) }
                .mapIndexed { i, t ->
                    Entry(
                        playlistId = LIKED_PLAYLIST_ID,
                        position = (existing.maxOfOrNull { it.position } ?: -1) + 1 + i,
                        trackId = t.id,
                        title = t.title,
                        artist = t.artist,
                        status = "Matched",
                    )
                }
        )
    }

    @Transaction
    suspend fun toggleLiked(t: Track) {
        setLiked(t, !(savedTrack(t.id)?.liked ?: false))
    }

    @Transaction
    suspend fun setLiked(t: Track, value: Boolean) {
        putTracks(listOf(t))
        val old = savedTrack(t.id) ?: SavedTrack(t.id)
        save(old.copy(liked = value))
        if (value) {
            ensureLikedPlaylist()
        } else removeTrackEntries(LIKED_PLAYLIST_ID, t.id)
    }

    @Query("SELECT * FROM tracks") suspend fun allTracks(): List<Track>
    @Query("SELECT * FROM playlists ORDER BY rowid") suspend fun allPlaylists(): List<Playlist>
    @Query("SELECT * FROM entries ORDER BY position, id") suspend fun allEntries(): List<Entry>
    @Query("SELECT * FROM library") suspend fun allSaved(): List<SavedTrack>
    @Upsert suspend fun saveAll(rows: List<SavedTrack>)

    @Query("DELETE FROM playlists WHERE id != :likedId") suspend fun clearUserPlaylists(likedId: String)
    @Query("DELETE FROM entries WHERE playlistId = :id") suspend fun clearPlaylistEntries(id: String)
    @Query("UPDATE library SET liked = 0 WHERE liked = 1") suspend fun clearLikes()

    @Query("DELETE FROM entries WHERE playlistId = :playlistId AND id IN (:ids)")
    suspend fun removeEntries(playlistId: String, ids: List<String>): Int

    @Transaction
    suspend fun moveSelectedEntries(source: String, selected: Set<String>, destination: String?, toTop: Boolean): Int {
        if (source == LIKED_PLAYLIST_ID || destination == LIKED_PLAYLIST_ID || findPlaylist(source) == null) return 0
        val current = playlistEntries(source)
        val (moving, remaining) = current.partition { it.id in selected }
        if (moving.isEmpty()) return 0
        if (destination == null || source == destination) {
            reorder(source, if (toTop) moving + remaining else remaining + moving)
        } else {
            if (findPlaylist(destination) == null) return 0
            reorder(destination, playlistEntries(destination) + moving)
            reorder(source, remaining)
        }
        return moving.size
    }

    @Transaction
    suspend fun reorder(id: String, ordered: List<Entry>) {
        entries(ordered.mapIndexed { i, e -> e.copy(playlistId = id, position = i) })
    }
}

@Database(
    entities = [Track::class, SavedTrack::class, Playlist::class, Entry::class, Snapshot::class],
    version = 1,
    exportSchema = false,
)
abstract class LibraryDb : RoomDatabase() {
    abstract fun library(): LibraryDao
}

val Context.preferences by preferencesDataStore("aura_preferences")

class Preferences(private val context: Context) {
    val values =
        context.preferences.data
            .catch { emit(emptyPreferences()) }
            .map { it.asMap().mapKeys { e -> e.key.name }.mapValues { e -> e.value.toString() } }

    suspend fun set(key: String, value: String) {
        context.preferences.edit { it[stringPreferencesKey(key)] = value }
    }

    internal suspend fun clearExpiredSleepTimer(deadline: Long) {
        val key = stringPreferencesKey("sleepUntil")
        context.preferences.edit { if (it[key]?.toLongOrNull() == deadline) it[key] = "0" }
    }

    suspend fun update(key: String, transform: (String?) -> String) {
        val entry = stringPreferencesKey(key)
        context.preferences.edit { it[entry] = transform(it[entry]) }
    }

    suspend fun setAll(values: Map<String,String>) {
        context.preferences.edit { prefs -> values.forEach { (key,value) -> prefs[stringPreferencesKey(key)]=value } }
    }

    internal suspend fun setAppearanceChoices(values: Map<String, String>) {
        context.preferences.edit { prefs ->
            val browsing = stringPreferencesKey(dev.aura.music.ui.appBackgroundKey(dev.aura.music.ui.InterfaceStyle.Spotify))
            if ("spotifyLiveBlur" in values && prefs[browsing] == null) {
                prefs[browsing] = dev.aura.music.ui.legacySpotifyAppBackground(
                    prefs[stringPreferencesKey("spotifyLiveBlur")],
                ).name
            }
            values.forEach { (key, value) -> prefs[stringPreferencesKey(key)] = value }
        }
    }

    suspend fun migratePlayerAppearance() {
        context.preferences.edit { p ->
            if(p[stringPreferencesKey("appearanceVersion")]!="2") {
                if(p[stringPreferencesKey("fullScreenCoverArtwork")]=="true")
                    p[stringPreferencesKey("playerLayout")]="Material expressive"
                p.remove(stringPreferencesKey("fullScreenCoverArtwork"))
                p.remove(stringPreferencesKey("expressivePlayerButtons"))
                p.remove(stringPreferencesKey("playerSliderStyle"))
                p[stringPreferencesKey("appearanceVersion")]="2"
            }
            val layoutKey = stringPreferencesKey("playerLayout")
            when (p[layoutKey]) {
                "Original", "Apple inspired" -> p[layoutKey] = dev.aura.music.ui.PlayerLayout.Classic.label
            }
            val motionKey = stringPreferencesKey(dev.aura.music.ui.MOTION_STYLE)
            if (p[motionKey] == "Uniform") p[motionKey] = dev.aura.music.ui.MotionStyle.Smooth.name
            val values=p.asMap().mapKeys{it.key.name}.mapValues{it.value.toString()}
            dev.aura.music.ui.migrateBackdropPreferences(values).forEach{(key,value)->p[stringPreferencesKey(key)]=value}
            dev.aura.music.ui.migratePulsePreferences(values).forEach { (key, value) -> p[stringPreferencesKey(key)] = value }
        }
    }

    suspend fun countListen(id:String) {
        context.preferences.edit { p ->
            val k=stringPreferencesKey("listenCount:$id")
            p[k]=((p[k]?.toLongOrNull() ?: 0)+1).coerceAtMost(1000000).toString()
        }
    }

    suspend fun adjustSongLyricOffset(id: String, delta: Long, reset: Boolean = false) {
        val key = stringPreferencesKey(dev.aura.music.lyrics.songLyricOffsetKey(id))
        context.preferences.edit { values ->
            val old = values[key]?.toLongOrNull()?.coerceIn(-15000, 15000) ?: 0
            values[key] = (if (reset) 0 else (old + delta).coerceIn(-15000, 15000)).toString()
        }
    }

    suspend fun get(key: String, fallback: String = "") = values.first()[key] ?: fallback
}
