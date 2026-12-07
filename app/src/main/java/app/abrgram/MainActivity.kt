package app.abrgram

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import app.abrgram.ui.*

class MainActivity: ComponentActivity() {
    private lateinit var model: MainViewModel
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model = ViewModelProvider(this)[MainViewModel::class.java]
        if(savedInstanceState == null) importShare(intent)
        setContent { AbrgramApp(model) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); importShare(intent) }
    @Suppress("DEPRECATION") private fun importShare(intent: Intent) {
        val uris = when(intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.toList().orEmpty()
            else -> emptyList()
        }
        // Temporary share grants are staged while this activity owns them; unlike SAF grants they do not survive restart.
        val generation = model.repository.session()
        if(uris.isNotEmpty()) model.perform {
            val staged = uris.map { uri ->
                var name = "file"
                contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if(cursor.moveToFirst()) name = cursor.getString(0) }
                name = name.substringAfterLast('/').substringAfterLast('\\').filter { it.code >= 32 }.take(255).ifBlank { "file" }
                if(name == "." || name == "..") name = "file"
                val target = java.io.File(filesDir, "imports/${java.util.UUID.randomUUID()}/$name").apply { parentFile!!.mkdirs() }
                contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
                val localUri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", target)
                localUri
            }
            if(generation != model.repository.session()) { staged.forEach { contentResolver.delete(it, null, null) }; error("session changed") }
            model.upload(staged, null, generation)
        }
    }
}
