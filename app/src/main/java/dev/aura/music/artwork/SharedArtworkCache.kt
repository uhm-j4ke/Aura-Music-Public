package dev.aura.music.artwork

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Same-key loads share work while visible callers remain active. The owner keeps normal coroutine
 * cancellation; a waiting caller can retry if that owner leaves the screen. No detached jobs,
 * Activity references or permanent per-key locks are retained.
 */
internal class SharedArtworkCache<T:Any>(private val capacity:Int) {
    init { require(capacity>0) }
    private val guard=Any()
    private val complete=LinkedHashMap<String,T>(capacity,.75f,true)
    private class Loading(val mutex:Mutex=Mutex(),var users:Int=0)
    private val loading=mutableMapOf<String,Loading>()
    fun peek(key:String):T?=synchronized(guard){complete[key]}
    internal val loadingKeys:Int get()=synchronized(guard){loading.size}
    suspend fun get(key:String,load:suspend ()->T?):T? {
        val entry=synchronized(guard) {
            complete[key]?.let{return it}
            loading.getOrPut(key){Loading()}.also{it.users++}
        }
        try {
            return entry.mutex.withLock {
                peek(key) ?: load()?.also {value->
                    synchronized(guard) {
                        complete[key]=value
                        while(complete.size>capacity)complete.remove(complete.keys.first())
                    }
                }
            }
        } finally {
            synchronized(guard){if(--entry.users==0)loading.remove(key)}
        }
    }
}
