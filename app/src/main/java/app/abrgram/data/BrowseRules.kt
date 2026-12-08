package app.abrgram.data

data class BrowseFilter(val type: String = "all", val days: Int = 0, val minBytes: Long = 0, val maxBytes: Long = Long.MAX_VALUE, val favorites: Boolean = false, val offline: Boolean = false) {
    val active get() = this != BrowseFilter()
    fun matches(node: Node, offlineIds: Set<String>, now: Long = System.currentTimeMillis()): Boolean {
        if(favorites && !node.favorite || offline && node.id !in offlineIds) return false
        if(type != "all" && when(type) { "folders" -> !node.folder; "images" -> !node.mime.startsWith("image/"); "videos" -> !node.mime.startsWith("video/"); "audio" -> !node.mime.startsWith("audio/"); "documents" -> node.folder || node.mime.startsWith("image/") || node.mime.startsWith("video/") || node.mime.startsWith("audio/"); else -> false }) return false
        if(days > 0 && node.modified < now - days * 86_400_000L) return false
        return node.folder || node.size in minBytes..maxBytes
    }
}
fun visibleDescendants(nodes: List<Node>, root: String): List<Node> {
    val byId = nodes.associateBy { it.id }
    return nodes.filter { node ->
        var cursor: Node? = node; val seen = mutableSetOf<String>(); var inside = false
        while(cursor != null) {
            if(!seen.add(cursor.id) || cursor.trashed) return@filter false
            if(cursor.id == root) inside = true
            cursor = cursor.parent?.let(byId::get)
        }
        inside
    }
}
fun coveredOfflineIds(nodes: List<Node>, pins: List<OfflinePin>): Set<String> = pins.flatMap { pin -> if(pin.folder) visibleDescendants(nodes, pin.id).map { it.id } else listOf(pin.id) }.toSet()

fun hiddenNode(node: Node, nodes: List<Node>): Boolean {
    val byId = nodes.associateBy { it.id }; var cursor: Node? = node; val seen = mutableSetOf<String>()
    while(cursor != null) { if(!seen.add(cursor.id) || cursor.trashed) return true; cursor = cursor.parent?.let(byId::get) }
    return false
}
