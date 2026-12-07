package app.abrgram.data

import java.util.UUID

object DefaultFolders {
    private val entries = listOf("photos" to "عکس ها", "videos" to "ویدیو ها", "files" to "فایل ها")
    fun pending(nodes: List<Node>, now: Long = System.currentTimeMillis()): List<Operation> = entries.mapNotNull { (key, name) ->
        val id = UUID.nameUUIDFromBytes("abrgram.default-folder.v1.$key".toByteArray(Charsets.UTF_8)).toString()
        // A renamed/moved/trashed canonical folder is a user choice, not a missing default.
        if(nodes.any { it.id == id } || nodes.any { it.parent == null && !it.trashed && sameName(it.name, name) }) null
        else Operation(id = "default-folder-v1-$key", kind = "create", target = id, node = Node(id = id, name = name, folder = true, modified = now), time = now)
    }
    fun sameName(a: String, b: String) = normalized(a).replace(" ", "") == normalized(b).replace(" ", "")
}

private const val MESSAGE_SHIFT = 20
private const val MESSAGE_MASK = (1L shl MESSAGE_SHIFT) - 1
fun confirmedHistoryMessage(id: Long, hasSendingState: Boolean) = !hasSendingState && id > 0 && id and MESSAGE_MASK == 0L
/** TDLib server IDs are shifted; subtracting one produces an invalid server cursor. */
fun olderHistoryCursor(oldestMessageId: Long): Long? {
    if(oldestMessageId <= 0) return null
    val base = oldestMessageId ushr MESSAGE_SHIFT
    val previous = if(oldestMessageId and MESSAGE_MASK == 0L) base - 1 else base
    return (previous shl MESSAGE_SHIFT).takeIf { previous > 0 }
}
fun retryAfterSeconds(reason: String): Long? = Regex("(?:retry after |FLOOD_WAIT_)([0-9]+)", RegexOption.IGNORE_CASE)
    .find(reason)?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(1, 86_400)

class MetadataIntegrityException: Exception("Remote metadata integrity check failed")
