package dev.aura.music.offline

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

internal enum class DownloadOwnership { None, Automatic, Manual }
internal data class SmartDownloadRecord(
    val id:String,val ownership:DownloadOwnership=DownloadOwnership.None,
    val listens:Int=0,val lastPlayed:Long=0,val reserved:Long=0,
    val dormant:Boolean=false,val retryAt:Long=0,val wanted:Long=0,
)

/** Atomic, non-secret metadata. Unrecognised/legacy downloads are always protected as manual. */
internal class SmartDownloadIndex(private val root:File) {
    private val records=linkedMapOf<String,SmartDownloadRecord>()
    init {
        root.listFiles()?.filter{it.extension=="properties"}?.forEach {file->
            runCatching {
                val p=Properties().apply{file.inputStream().use(::load)}
                val id=p.getProperty("id") ?: return@runCatching
                val ownership=runCatching{DownloadOwnership.valueOf(p.getProperty("ownership"))}
                    .getOrDefault(DownloadOwnership.Manual)
                records[id]=SmartDownloadRecord(id,ownership,
                    (p.getProperty("listens")?.toIntOrNull() ?: 0).coerceIn(0,1000000),
                    p.getProperty("lastPlayed")?.toLongOrNull() ?: 0L,
                    p.getProperty("reserved")?.toLongOrNull() ?: 0L,
                    p.getProperty("dormant")=="true",p.getProperty("retryAt")?.toLongOrNull() ?: 0L,p.getProperty("wanted")?.toLongOrNull() ?: 0L)
            }
        }
    }
    private fun file(id:String)=File(root,MessageDigest.getInstance("SHA-256")
        .digest(id.toByteArray()).joinToString(""){"%02x".format(it)}+".properties")
    private fun put(value:SmartDownloadRecord):SmartDownloadRecord {
        root.mkdirs()
        val p=Properties().apply {
            setProperty("id",value.id);setProperty("ownership",value.ownership.name)
            setProperty("listens",value.listens.toString());setProperty("lastPlayed",value.lastPlayed.toString())
            setProperty("reserved",value.reserved.toString());setProperty("dormant",value.dormant.toString())
            setProperty("retryAt",value.retryAt.toString());setProperty("wanted",value.wanted.toString())
        }
        val dest=file(value.id);val temp=File(root,dest.name+".tmp")
        temp.outputStream().use{p.store(it,"Aura automatic download policy; no credentials or media URLs")}
        Files.move(temp.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)
        records[value.id]=value
        return value
    }
    @Synchronized fun all()=records.values.toList()
    @Synchronized fun get(id:String)=records[id] ?: SmartDownloadRecord(id)
    @Synchronized fun automatic(id:String)=records[id]?.ownership==DownloadOwnership.Automatic
    @Synchronized fun listened(id:String,now:Long)=put(get(id).let{it.copy(
        listens=(it.listens+1).coerceAtMost(1000000),lastPlayed=now,dormant=false,retryAt=0)})
    @Synchronized fun touch(id:String,now:Long) {if(automatic(id))put(get(id).copy(lastPlayed=now))}
    @Synchronized fun promote(id:String)=put(get(id).copy(ownership=DownloadOwnership.Manual,reserved=0))
    @Synchronized fun claim(id: String, expected: SmartDownloadRecord? = null): Boolean {
        val current = get(id)
        // The user may have removed or kept the download while the scheduler loaded its track.
        if (current.ownership == DownloadOwnership.Manual || (expected != null && current != expected)) return false
        put(current.copy(ownership = DownloadOwnership.Automatic, dormant = false))
        return true
    }
    @Synchronized fun wanted(id:String,bytes:Long) {if(automatic(id))put(get(id).copy(wanted=bytes.coerceAtLeast(0)))}
    @Synchronized fun restart(id:String) {if(automatic(id))put(get(id).copy(retryAt=0,dormant=false))}
    @Synchronized fun reserve(id:String,bytes:Long) {if(automatic(id))put(get(id).copy(reserved=bytes.coerceAtLeast(0)))}
    @Synchronized fun release(id:String) {if(automatic(id))put(get(id).copy(reserved=0))}
    @Synchronized fun evicted(id:String) {if(automatic(id))put(get(id).copy(reserved=0,dormant=true))}
    @Synchronized fun failed(id:String,retryAt:Long) {if(automatic(id))put(get(id).copy(reserved=0,retryAt=retryAt))}
    @Synchronized fun userRemoved(id:String)=put(get(id).copy(ownership=DownloadOwnership.None,
        listens=0,reserved=0,dormant=true,retryAt=0))
}
