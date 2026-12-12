package dev.aura.music.offline

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

/** Durable public metadata only. Expiring media URLs and account headers never enter this index. */
class OfflineFileIndex(private val root: File) {
    private val metadata = HashMap<String,Properties>()
    data class Entry(val format: Int, val length: Long)
    private fun directory(id: String) = File(root, MessageDigest.getInstance("SHA-256")
        .digest(id.toByteArray()).joinToString("") { "%02x".format(it) })
    fun partial(id: String) = File(directory(id), "audio.part")
    fun audio(id: String) = File(directory(id), "audio.complete")
    fun artwork(id: String) = File(directory(id), "cover")
    private fun meta(id: String) = File(directory(id), "metadata.properties")
    private fun read(id: String) = metadata.getOrPut(id) { Properties().apply {
        runCatching { meta(id).takeIf { it.isFile }?.inputStream()?.use { load(it) } }
    } }
    private fun save(id: String, p: Properties) {
        directory(id).mkdirs()
        val temp = File(directory(id), "metadata.tmp")
        temp.outputStream().use { p.store(it, "Aura offline audio; no stream credentials") }
        Files.move(temp.toPath(), meta(id).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
    @Synchronized fun prepare(id: String, format: Int, length: Long, alternateAudioRoute: Boolean = false): File {
        require(format > 0 && length > 0)
        val p = read(id)
        if (p.getProperty("format") != format.toString() || p.getProperty("length") != length.toString() ||
            (p.getProperty("alternateAudioRoute") == "true") != alternateAudioRoute) {
            partial(id).delete(); audio(id).delete()
            p.setProperty("complete", "false")
        }
        if (partial(id).length() > length) partial(id).delete()
        p.setProperty("format", format.toString()); p.setProperty("length", length.toString())
        p.setProperty("alternateAudioRoute", alternateAudioRoute.toString())
        save(id,p)
        return partial(id)
    }
    @Synchronized fun completed(id: String): File? {
        val p = read(id); val length = p.getProperty("length")?.toLongOrNull() ?: return null
        return audio(id).takeIf { p.getProperty("complete") == "true" && length > 0 && it.isFile && it.length() == length }
    }
    @Synchronized fun complete(id: String) {
        val p = read(id); val length = p.getProperty("length")?.toLongOrNull() ?: 0
        val file = partial(id)
        if (length <= 0 || file.length() != length) throw IOException("The audio download is incomplete.")
        Files.move(file.toPath(), audio(id).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        p.setProperty("complete","true"); save(id,p)
    }
    @Synchronized fun setOriginalArtwork(id: String, url: String?) {
        val p = read(id)
        if (!p.containsKey("artwork")) { p.setProperty("artwork",url.orEmpty()); save(id,p) }
    }
    @Synchronized fun originalArtwork(id: String): String? = read(id).getProperty("artwork")?.ifBlank { null }
    @Synchronized fun setError(id: String, message: String?) {
        val p=read(id); if (message == null) p.remove("error") else p.setProperty("error",message.take(240)); save(id,p)
    }
    @Synchronized fun error(id: String): String? = read(id).getProperty("error")
    @Synchronized fun remove(id: String) { directory(id).deleteRecursively(); metadata.remove(id) }
    @Synchronized fun diskBytes(id:String):Long = directory(id).listFiles()?.sumOf {it.length()} ?: 0L
    fun availableBytes(): Long { root.mkdirs(); return root.usableSpace }
}
