package dev.aura.music.offline

import dev.aura.music.LOW_ENERGY_SMART_DOWNLOADS
import dev.aura.music.lowEnergyOptionEnabled

internal const val SMART_DISABLED = 201
internal const val SMART_STORAGE = 203
internal const val SMART_LOW_ENERGY = 204
internal val SMART_POLICY_STOP_REASONS = setOf(SMART_DISABLED, SMART_STORAGE, SMART_LOW_ENERGY)

/** Automatic storage is separate from the user's explicit downloads. */
internal data class SmartDownloadSettings(
    val enabled:Boolean=false,
    val listens:Int=3,
    val limitBytes:Long=1024L*1024*1024,
    val lowEnergyPaused: Boolean = false,
) {
    val pauseReason: Int?
        get() = when {
            !enabled -> SMART_DISABLED
            lowEnergyPaused -> SMART_LOW_ENERGY
            else -> null
        }

    fun pauseReasonForJob(active: Boolean, currentStopReason: Int): Int? {
        val running = active && currentStopReason == 0
        return when (pauseReason) {
            SMART_DISABLED -> SMART_DISABLED.takeIf { running || currentStopReason == SMART_STORAGE || currentStopReason == SMART_LOW_ENERGY }
            SMART_LOW_ENERGY -> SMART_LOW_ENERGY.takeIf { running }
            else -> null
        }
    }

    companion object {
        fun from(p:Map<String,String>)=SmartDownloadSettings(
            p["smartDownloads"]=="true",
            (p["smartDownloadPlays"]?.toIntOrNull() ?: 3).coerceIn(1,10),
            (p["smartDownloadLimit"]?.toLongOrNull() ?: 1024L).coerceIn(250L,2048L)*1024*1024,
            lowEnergyOptionEnabled(p, LOW_ENERGY_SMART_DOWNLOADS))
    }
}

/** Counts actual playback time, not seek distance or brief previews. Main-looper confined. */
internal class QualifiedListenTracker {
    private var entry:String?=null
    private var track:String?=null
    private var duration=0L
    private var lastTime:Long?=null
    private var wasPlaying=false
    private var heard=0L
    private var awarded=false
    fun reset() {entry=null;track=null;lastTime=null;wasPlaying=false;heard=0;awarded=false}
    fun advance(entryId:String?,trackId:String?,durationMs:Long,now:Long,playing:Boolean):String? {
        if(entry!=entryId || track!=trackId) {
            reset();entry=entryId;track=trackId;duration=durationMs
        }
        if(durationMs>0)duration=durationMs
        val before=lastTime
        if(before!=null && wasPlaying && track!=null)
            heard+=(now-before).coerceIn(0L,2000L)
        lastTime=now;wasPlaying=playing
        val required=if(duration>0)minOf(30000L,(duration/2).coerceAtLeast(1000L)) else 30000L
        return if(!awarded && heard>=required && track!=null) {
            awarded=true;track
        } else null
    }
}

internal data class SmartBudgetItem(
    val id:String,val bytes:Long,val reserved:Long,val lastPlayed:Long,
    val automatic:Boolean,val removable:Boolean,
)
internal data class SmartBudgetPlan(val fits:Boolean,val evict:List<String> = emptyList())
internal fun planSmartSpace(requestedId:String,wanted:Long,items:List<SmartBudgetItem>,
    limit:Long,pinned:String?):SmartBudgetPlan {
    if(wanted>limit || wanted<0)return SmartBudgetPlan(false)
    val others=items.filter{it.automatic && it.id!=requestedId}
    var cost=others.sumOf{maxOf(it.bytes,it.reserved)}+wanted
    if(cost<=limit)return SmartBudgetPlan(true)
    val victims=mutableListOf<String>()
    for(item in others.filter{it.removable && it.id!=pinned}.sortedWith(
        compareBy<SmartBudgetItem>{it.lastPlayed}.thenBy{it.id})) {
        victims+=item.id;cost-=maxOf(item.bytes,item.reserved)
        if(cost<=limit)return SmartBudgetPlan(true,victims)
    }
    // Do not clear a useful backup when even all eligible removals cannot make it fit.
    return SmartBudgetPlan(false)
}
