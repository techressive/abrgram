package app.abrgram.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.UUID

val Wire = Json { ignoreUnknownKeys = true; encodeDefaults = true }
fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
fun normalized(value: String): String = value.lowercase(java.util.Locale.ROOT).replace('ي', 'ی').replace('ك', 'ک')
    .replace("\u200c", "").replace("\u0640", "").replace(Regex("[\\u064B-\\u065F\\u0670]"), "").trim()
fun latinDigits(value: String): String = value.map { c -> when(c) { in '۰'..'۹' -> '0' + (c - '۰'); in '٠'..'٩' -> '0' + (c - '٠'); else -> c } }.joinToString("")

fun normalizedPhone(value: String): String {
    val clean = latinDigits(value).filterNot { it.isWhitespace() || it in "()-" }
    val international = when {
        clean.startsWith("00") -> "+" + clean.drop(2)
        clean.startsWith("+") -> clean
        clean.startsWith("09") && clean.length == 11 -> "+98" + clean.drop(1)
        clean.startsWith("9") && clean.length == 10 -> "+98$clean"
        else -> "+$clean"
    }
    require(international.matches(Regex("\\+[1-9][0-9]{6,14}"))) { "phone" }
    return international
}

@Serializable
data class Node(
    val id: String = UUID.randomUUID().toString(), val parent: String? = null, val name: String,
    val folder: Boolean = false, val size: Long = 0, val mime: String = "application/octet-stream",
    val messageId: Long = 0, val checksum: String = "", val favorite: Boolean = false,
    val trashed: Boolean = false, val modified: Long = System.currentTimeMillis()
)
@Serializable
data class Operation(
    val id: String = UUID.randomUUID().toString(), val kind: String, val target: String,
    val node: Node? = null, val text: String = "", val parent: String? = null,
    val flag: Boolean = false, val time: Long = System.currentTimeMillis()
)
@Serializable
data class Envelope(val version: Int = 1, val body: String, val checksum: String) {
    companion object {
        const val PREFIX = "ABRGRAM_EVENT_V1\n"
        fun encode(op: Operation): String {
            val body = Wire.encodeToString(op)
            return PREFIX + Wire.encodeToString(Envelope(body = body, checksum = sha256(body.toByteArray(Charsets.UTF_8))))
        }
        fun decode(text: String): Operation {
            require(text.startsWith(PREFIX))
            val value = Wire.decodeFromString<Envelope>(text.removePrefix(PREFIX))
            require(value.version == 1 && value.checksum == sha256(value.body.toByteArray(Charsets.UTF_8))) { "integrity" }
            return Wire.decodeFromString(value.body)
        }
    }
}
class Filesystem {
    private val seen = mutableSetOf<String>()
    private val state = linkedMapOf<String, Node>()
    val nodes get() = state.values.toList()
    fun accepted(id: String) = id in seen
    fun hidden(node: Node): Boolean {
        var cursor: Node? = node
        val visited = mutableSetOf<String>()
        while(cursor != null) {
            if (!visited.add(cursor.id) || cursor.trashed) return true
            cursor = cursor.parent?.let(state::get)
        }
        return false
    }
    fun apply(op: Operation) {
        if (op.id in seen) return
        val old = state[op.target]
        val next = when(op.kind) {
            "create" -> { require(old == null && op.node?.id == op.target) { "duplicate" }; requireNotNull(op.node) }
            "rename" -> requireNotNull(old).copy(name = op.text, modified = op.time)
            "move" -> requireNotNull(old).copy(parent = op.parent, modified = op.time)
            "favorite" -> requireNotNull(old).copy(favorite = op.flag)
            "trash" -> requireNotNull(old).copy(trashed = true)
            "restore" -> requireNotNull(old).copy(trashed = false, parent = op.parent)
            else -> error("unsupported")
        }
        require(next.name.isNotBlank() && next.name !in listOf(".", "..") && next.name.length <= 255 && next.name.none { it == '/' || it == '\\' || it.code < 32 }) { "name" }
        next.parent?.let { parent -> require(state[parent]?.folder == true) { "parent" }; if(op.kind in listOf("create", "move", "restore")) require(!hidden(requireNotNull(state[parent]))) { "trashed parent" } }
        var parent = next.parent
        val visited = mutableSetOf(next.id)
        while(parent != null) { require(visited.add(parent)) { "cycle" }; parent = state[parent]?.parent }
        if (!next.trashed) require(state.values.none { it.id != next.id && !it.trashed && it.parent == next.parent && normalized(it.name) == normalized(next.name) }) { "duplicate" }
        state[next.id] = next
        seen += op.id
    }
    companion object {
        /** Telegram server message ordering is the shared total order. Rejected conflicting operations never erase valid state. */
        fun replay(events: List<Pair<Long, Operation>>): Pair<Filesystem, Int> {
            val fs = Filesystem(); var rejected = 0
            events.sortedBy { it.first }.forEach { (_, op) -> try { fs.apply(op) } catch (_: IllegalArgumentException) { rejected++ } catch (_: IllegalStateException) { rejected++ } }
            return fs to rejected
        }
    }
}
