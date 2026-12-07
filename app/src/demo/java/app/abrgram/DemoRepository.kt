package app.abrgram

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import app.abrgram.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A real local-only filesystem for interface exploration. Never instantiates TelegramClient. */
class DemoRepository(context: Context, dao: CacheDao, private val auth: DemoAuthentication): CloudRepository(context, null, dao) {
    private val mutex = Mutex()
    private val journal = AtomicFile(File(context.filesDir, "demo-operations.json"))
    private val content = File(context.filesDir, "demo-content").apply { mkdirs() }
    private var events = emptyList<Operation>()
    private var fs = Filesystem()
    private var loaded = false

    override suspend fun initialize() = withContext(Dispatchers.IO) { mutex.withLock {
        if(loaded) return@withLock
        accountName.value = context.getString(R.string.demo_user)
        accountPhone.value = "+989120000000"
        if(journal.baseFile.exists()) {
            events = Wire.decodeFromString(journal.openRead().bufferedReader().use { it.readText() })
        } else {
            events = samples()
            persist(events)
        }
        fs = Filesystem.replay(events.mapIndexed { index, op -> index.toLong() to op }).first
        publish()
        loaded = true
    } }
    override suspend fun sync() { initialize() }
    override suspend fun commit(op: Operation, expectedSession: Long) = mutex.withLock {
        check(loaded)
        val trial = Filesystem.replay(events.mapIndexed { index, item -> index.toLong() to item }).first
        trial.apply(op)
        val next = events + op
        persist(next)
        events = next; fs = trial
        publish()
    }
    private fun persist(ops: List<Operation>) {
        val stream = journal.startWrite()
        try { stream.write(Wire.encodeToString(ops).toByteArray(Charsets.UTF_8)); journal.finishWrite(stream) }
        catch(e: Exception) { journal.failWrite(stream); throw e }
    }
    private suspend fun publish() { dao.replaceNodes(fs.nodes.map { CachedNode(it.id, Wire.encodeToString(it)) }) }
    private fun keep(file: File): Pair<String, Long> {
        val digest = hashFile(file)
        val target = File(content, digest)
        if(file != target) { if(!target.exists()) file.copyTo(target); file.delete() }
        return digest to target.length()
    }
    override suspend fun importLocal(uri: Uri, parent: String?) = withContext(Dispatchers.IO) {
        var name = "file"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if(it.moveToFirst()) name = it.getString(0) }
        val temp = File.createTempFile("import-", ".tmp", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
            val (checksum, size) = keep(temp)
            val node = Node(name = name, parent = parent, mime = context.contentResolver.getType(uri) ?: "application/octet-stream", size = size, checksum = checksum)
            commit(Operation(kind = "create", target = node.id, node = node))
        } finally { temp.delete() }
    }
    override suspend fun cachedDownload(node: Node): File = withContext(Dispatchers.IO) {
        require(!node.folder && node.checksum.matches(Regex("[0-9a-f]{64}")))
        val file = File(content, node.checksum)
        check(file.isFile && hashFile(file) == node.checksum)
        file
    }
    override suspend fun saveOffline(node: Node): File {
        val file = cachedDownload(node)
        dao.saveOffline(OfflineFile(node.id, file.absolutePath, System.currentTimeMillis()))
        return file
    }
    override suspend fun logout() { auth.logout() }
    override suspend fun uploadContent(path: String, operationId: String, expectedSession: Long): Long = error("No cloud transfers in the interface demo")
    override suspend fun enqueueTransfer(row: Transfer) { error("Use local import in the interface demo") }

    private fun samples(): List<Operation> {
        val result = mutableListOf<Operation>()
        fun add(node: Node): Node { result += Operation(kind = "create", target = node.id, node = node); return node }
        fun local(name: String, mime: String, parent: String? = null, favorite: Boolean = false, write: (File) -> Unit): Node {
            val temp = File.createTempFile("sample-", ".tmp", context.cacheDir)
            write(temp)
            val (checksum, size) = keep(temp)
            return add(Node(name = name, parent = parent, mime = mime, size = size, checksum = checksum, favorite = favorite))
        }
        val photos = add(Node(name = "خاطره‌ها", folder = true))
        val docs = add(Node(name = "اسناد من", folder = true))
        add(Node(name = "پوشه خالی", folder = true, parent = docs.id))
        val image = local("یک روز آرام.png", "image/png", photos.id, true) { file ->
            val bitmap = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap); val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 0f, 600f, intArrayOf(Color.rgb(217, 235, 255), Color.rgb(248, 240, 222)), null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, 900f, 600f, paint); paint.shader = null
            paint.color = Color.rgb(255, 220, 144); canvas.drawCircle(640f, 170f, 64f, paint)
            paint.color = Color.rgb(95, 152, 156); canvas.drawPath(Path().apply { moveTo(0f, 450f); lineTo(260f, 230f); lineTo(570f, 520f); lineTo(900f, 330f); lineTo(900f, 600f); lineTo(0f, 600f); close() }, paint)
            paint.color = Color.rgb(48, 111, 125); canvas.drawOval(-130f, 440f, 1030f, 920f, paint)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        }
        local("راهنمای نسخه آزمایشی.txt", "text/plain", favorite = true) { it.writeText("به ابرگرام خوش آمدی!\n\nاین فایل نمونه است. این نسخه فقط برای بررسی رابط برنامه است.\nهر شماره و کدی پذیرفته می‌شود و هیچ اطلاعاتی به تلگرام ارسال نمی‌شود.\n\nپوشه بساز، نام فایل‌ها را تغییر بده، جستجو کن و حالت تاریک را امتحان کن.\nفایل‌هایی که اضافه می‌کنی فقط روی همین دستگاه نگه داشته می‌شوند.") }
        local("برنامه سفر.pdf", "application/pdf", docs.id) { file ->
            val pdf = PdfDocument(); val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
            page.canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(57, 120, 246); textSize = 32f }
            page.canvas.drawText("Abrgram", 48f, 80f, paint)
            paint.color = Color.DKGRAY; paint.textSize = 18f
            listOf("LOCAL INTERFACE DEMO", "A sample PDF for preview testing.", "No Telegram connection or API key is used.").forEachIndexed { index, line -> page.canvas.drawText(line, 48f, 145f + index * 36, paint) }
            pdf.finishPage(page); file.outputStream().use { pdf.writeTo(it) }; pdf.close()
        }
        local("یادداشت‌های سفر.zip", "application/zip") { file -> ZipOutputStream(file.outputStream()).use { zip -> zip.putNextEntry(ZipEntry("readme.txt")); zip.write("Abrgram local demo archive".toByteArray()); zip.closeEntry() } }
        local("صدای نمونه.wav", "audio/wav") { file ->
            val rate = 16000; val samples = rate * 2; val data = java.nio.ByteBuffer.allocate(44 + samples * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            data.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(samples * 2)
            repeat(samples) { n -> data.putShort((kotlin.math.sin(2 * Math.PI * 440 * n / rate) * 5000).toInt().toShort()) }
            file.writeBytes(data.array())
        }
        local("ویدیوی نمونه.mp4", "video/mp4") { file -> context.assets.open("demo-clip.mp4").use { input -> file.outputStream().use { input.copyTo(it) } } }
        local("فهرست نمونه.json", "application/json") { it.writeText("{\"app\":\"Abrgram\",\"mode\":\"local-interface-demo\"}") }
        val deleted = local("یادداشت قدیمی.txt", "text/plain") { it.writeText("این فایل برای آزمایش بازیابی از سطل زباله است.") }
        result += Operation(kind = "trash", target = deleted.id)
        // The sample picture can also be found through the offline shortcut.
        // Its actual offline cache row is populated when the user selects that action.
        return result
    }
}
