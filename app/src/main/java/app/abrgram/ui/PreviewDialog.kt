@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.abrgram.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.abrgram.R
import app.abrgram.data.Node
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import java.io.File

@Composable fun PreviewDialog(node: Node, vm: MainViewModel, close: () -> Unit) {
    var file by remember(node.id) { mutableStateOf<File?>(null) }
    var failed by remember(node.id) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(node.id, retry) {
        failed = false
        file = null
        var lease: app.abrgram.data.CacheLease? = null
        try { lease = vm.preview(node); file = lease.file; awaitCancellation() }
        catch(e: CancellationException) { throw e } catch (_: Exception) { failed = true }
        finally { lease?.close() }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(modifier = Modifier.fillMaxSize(), topBar = { TopAppBar(title = { Text(node.name, maxLines = 1) }, navigationIcon = { IconButton(onClick = close) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) } }, actions = { IconButton(enabled = file != null, onClick = { file?.let { local -> scope.launch { try { withContext(Dispatchers.IO) { shareFile(context, local, node) } } catch (_: Exception) { failed = true } } } }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) } }) }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                val local = file
                when {
                    failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(stringResource(R.string.preview_failed)); TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry)) } }
                    local == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) { CircularProgressIndicator(); Text(stringResource(R.string.preview_loading)) }
                    node.mime.startsWith("image/") -> {
                        var zoom by remember { mutableFloatStateOf(1f) }
                        var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                        val transform = rememberTransformableState { scale, pan, _ -> zoom = (zoom * scale).coerceIn(1f, 6f); offset = if(zoom == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan }
                        AsyncImage(model = local, contentDescription = node.name, modifier = Modifier.fillMaxSize().transformable(transform).graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y })
                    }
                    node.mime.startsWith("video/") || node.mime.startsWith("audio/") -> MediaPreview(local, node.mime)
                    node.mime == "application/pdf" -> PdfPreview(local)
                    node.mime.startsWith("text/") -> TextPreview(local)
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) { FileIcon(node); Text(stringResource(R.string.unsupported_preview)); Button(onClick = { scope.launch { try { withContext(Dispatchers.IO) { openFile(context, local, node) } } catch (_: Exception) { failed = true } } }) { Text(stringResource(R.string.open_with)) } }
                }
            }
        }
    }
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable private fun MediaPreview(file: File, mime: String) {
    val context = LocalContext.current
    val player = remember(file) { ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.Builder().setUri(android.net.Uri.fromFile(file)).setMimeType(mime).build()); prepare() } }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = true; controllerShowTimeoutMs = 0 } }, modifier = Modifier.fillMaxSize())
}
@Composable private fun TextPreview(file: File) {
    var content by remember { mutableStateOf("") }
    LaunchedEffect(file) { content = withContext(Dispatchers.IO) { file.inputStream().bufferedReader().use { reader -> val chars = CharArray(128 * 1024); val count = reader.read(chars); if(count > 0) String(chars, 0, count) else "" } } }
    SelectionContainerCompat(content)
}
@Composable private fun SelectionContainerCompat(content: String) { androidx.compose.foundation.text.selection.SelectionContainer { Text(content, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) } }
@Composable private fun PdfPreview(file: File) {
    var count by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(file) {
        try { count = withContext(Dispatchers.IO) { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { it.pageCount } } }
        catch (_: Exception) { failed = true }
    }
    if(failed) Text(stringResource(R.string.preview_failed))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items((0 until count).toList()) { page ->
            var bitmap by remember(page) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(page) {
                bitmap = withContext(Dispatchers.IO) {
                    PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer -> renderer.openPage(page).use { item ->
                        val width = minOf(item.width, 1200)
                        val height = (item.height.toDouble() / item.width * width).toInt().coerceIn(1, 2000)
                        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); item.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                    } }
                }
            }
            bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth()) }
        }
    }
}
private fun shareUri(context: Context, file: File, node: Node): android.net.Uri {
    val target = File(context.cacheDir, "shared/${app.abrgram.data.sha256(node.id.toByteArray())}/${node.name}").apply { parentFile!!.mkdirs() }
    if(target != file) file.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
    return FileProvider.getUriForFile(context, "${context.packageName}.files", target)
}
fun shareFile(context: Context, file: File, node: Node) {
    val uri = shareUri(context, file, node)
    val intent = Intent(Intent.ACTION_SEND).setType(node.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
private fun openFile(context: Context, file: File, node: Node) {
    val uri = shareUri(context, file, node)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, node.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.open_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
