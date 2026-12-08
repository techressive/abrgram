package app.abrgram.provider

import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

/** A close callback owns its claim until durable queue publication is complete. */
class DraftWrites {
    private val owners = ConcurrentHashMap<String, Any>()
    fun claim(id: String, stillWritable: () -> Boolean): Closeable? {
        val owner = Any()
        if(owners.putIfAbsent(id, owner) != null) return null
        try {
            if(!stillWritable()) { owners.remove(id, owner); return null }
            return Closeable { owners.remove(id, owner) }
        } catch(e: Exception) { owners.remove(id, owner); throw e }
    }
}
