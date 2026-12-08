package app.abrgram.provider

import app.abrgram.data.normalized
import java.io.FileNotFoundException
import java.util.UUID

data class DocumentId(val session: Long, val key: String) {
    override fun toString() = "$session:$key"
    companion object {
        fun parse(value: String, currentSession: Long): DocumentId {
            val parts = value.split(':', limit = 2)
            if(parts.size != 2 || parts[0].toLongOrNull() != currentSession || currentSession < 0) throw FileNotFoundException("stale document")
            val key = parts[1]
            if(key != "root" && runCatching { UUID.fromString(key).toString() == key }.getOrDefault(false).not()) throw FileNotFoundException("invalid document")
            return DocumentId(currentSession, key)
        }
    }
}
fun safeDocumentName(name: String): String {
    val value = name.trim()
    require(value.isNotEmpty() && value !in setOf(".", "..") && value.length <= 255 && value.toByteArray(Charsets.UTF_8).size <= 255 && value.none { it == '/' || it == '\\' || it.code < 32 }) { "invalid name" }
    return value
}
fun uniqueDocumentName(name: String, existing: Collection<String>): String {
    val clean = safeDocumentName(name); val used = existing.map(::normalized).toSet()
    if(normalized(clean) !in used) return clean
    val split = clean.lastIndexOf('.').takeIf { it > 0 } ?: clean.length
    val base = clean.take(split); val extension = clean.drop(split)
    for(number in 2..10000) {
        val suffix = " ($number)$extension"
        var stem = base
        while(stem.isNotEmpty() && (stem + suffix).toByteArray(Charsets.UTF_8).size > 255) stem = stem.substring(0, Character.offsetByCodePoints(stem, stem.length, -1))
        if(stem.isEmpty()) continue
        val candidate = stem + suffix
        if(normalized(candidate) !in used) return candidate
    }
    error("too many duplicates")
}
