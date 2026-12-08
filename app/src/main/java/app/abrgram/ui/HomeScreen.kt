@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.abrgram.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import app.abrgram.R
import app.abrgram.data.*

@Composable fun HomeScreen(nodes: List<Node>, prefs: Preferences, shortcut: (Int) -> Unit, open: (Node) -> Unit, actions: (Node) -> Unit, upload: () -> Unit) {
    val files = nodes.filterNot { it.folder }
    LazyColumn(contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.hello), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.welcome_title), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        } }
        item {
            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.cloud_storage), color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium)
                        Text(sizeLabel(files.sumOf { it.size }, prefs.persianNumbers), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                        Text(stringResource(R.string.file_count, digits(files.size.toString(), prefs.persianNumbers)), color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .85f), style = MaterialTheme.typography.bodyMedium)
                    }
                    Icon(Icons.Rounded.CloudQueue, null, Modifier.size(66.dp), tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = .85f))
                }
            }
        }
        item { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.categories), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val categories = listOf(R.string.images, R.string.videos, R.string.music, R.string.documents, R.string.archives, R.string.other)
            categories.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { label ->
                    val appearance = categoryAppearance(label)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).clickable { shortcut(label) }.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Box(Modifier.size(46.dp).background(appearance.second.copy(alpha = .11f), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) { Icon(appearance.first, null, Modifier.size(25.dp), tint = appearance.second) }
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        Text(digits(files.count { category(it) == label }.toString(), prefs.persianNumbers), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } }
            }
        } }
        item { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.quick_access), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(shape = RoundedCornerShape(20.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    listOf(R.string.favorites to Icons.Rounded.StarOutline, R.string.recent to Icons.Rounded.History, R.string.offline to Icons.Rounded.OfflinePin, R.string.trash to Icons.Rounded.DeleteOutline).forEach { (label, icon) ->
                        Column(Modifier.weight(1f).clickable { shortcut(label) }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(icon, null, tint = if(label == R.string.favorites) Color(0xFFE0A12E) else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(stringResource(label), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        } }
        item { Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(stringResource(R.string.recent), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Text(stringResource(R.string.recent_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            TextButton(onClick = { shortcut(R.string.recent) }) { Text(stringResource(R.string.see_all)) }
        } }
        if(files.isEmpty()) item { EmptyState(R.string.empty_title, R.string.empty_description, upload, compact = true) }
        else items(files.sortedByDescending { it.modified }.take(5), key = { it.id }) { node -> FileRow(node, prefs, false, false, { open(node) }, {}, { actions(node) }) }
    }
}
fun categoryAppearance(category: Int): Pair<ImageVector, Color> = when(category) {
    R.string.images -> Icons.Rounded.Image to Color(0xFF9A69D8)
    R.string.videos -> Icons.Rounded.PlayCircle to Color(0xFFE18456)
    R.string.music -> Icons.Rounded.MusicNote to Color(0xFFDC7298)
    R.string.documents -> Icons.Rounded.Description to Color(0xFF5187DC)
    R.string.archives -> Icons.Rounded.FolderZip to Color(0xFFE0AC43)
    else -> Icons.Rounded.Widgets to Color(0xFF52A698)
}
@Composable fun FileIcon(node: Node, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as app.abrgram.AbrgramApplication
    val connected by app.telegram.connection.collectAsStateWithLifecycle()
    val offlineRevision by app.offlineRevision.collectAsStateWithLifecycle()
    var thumbnail by remember(node.id) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(node.id, node.checksum, connected, offlineRevision) {
        var lease: CacheLease? = null
        try { lease = app.repository.thumbnail(node); thumbnail = lease?.file; awaitCancellation() }
        catch(e: CancellationException) { throw e } catch(_: Exception) { thumbnail = null }
        finally { lease?.close() }
    }
    val appearance = if(node.folder) Icons.Rounded.Folder to Color(0xFFE4AD43) else categoryAppearance(category(node))
    Box(modifier.size(48.dp).background(appearance.second.copy(alpha = .12f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        if(thumbnail != null) AsyncImage(model = thumbnail, contentDescription = node.name, onError = { thumbnail = null }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)))
        else Icon(appearance.first, null, Modifier.size(27.dp), tint = appearance.second)
    }
}
@Composable fun FileRow(node: Node, prefs: Preferences, selected: Boolean, offline: Boolean, click: () -> Unit, longClick: () -> Unit, more: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = if(selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().combinedClickable(onClick = click, onLongClick = longClick).padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if(selected) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.CheckCircle, stringResource(R.string.select), tint = MaterialTheme.colorScheme.primary) } else FileIcon(node)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(node.name, style = textDirectionStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if(node.favorite) Icon(Icons.Rounded.Star, stringResource(R.string.favorites), Modifier.size(13.dp), tint = Color(0xFFE0A12E))
                    if(offline) Icon(Icons.Rounded.OfflinePin, stringResource(R.string.offline), Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(if(node.folder) stringResource(R.string.folder) else sizeLabel(node.size, prefs.persianNumbers), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(dateLabel(node.modified, prefs.persianNumbers), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = more) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
@Composable private fun textDirectionStyle() = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.ContentOrRtl)
@Composable fun FileTile(node: Node, prefs: Preferences, selected: Boolean, click: () -> Unit, longClick: () -> Unit, more: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = if(selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
        Column(Modifier.combinedClickable(onClick = click, onLongClick = longClick).padding(12.dp)) {
            Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) { FileIcon(node, Modifier.fillMaxSize()) }
            Text(node.name, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.ContentOrRtl))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if(node.folder) stringResource(R.string.folder) else sizeLabel(node.size, prefs.persianNumbers), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = more) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more), Modifier.size(18.dp)) }
            }
        }
    }
}
@Composable fun EmptyState(title: Int, description: Int, action: (() -> Unit)?, compact: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = if(compact) 20.dp else 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(Icons.Rounded.CloudQueue, null, Modifier.size(if(compact) 54.dp else 76.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = .65f))
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(stringResource(description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, lineHeight = 25.sp)
        if(action != null) TextButton(onClick = action) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.upload_file)) }
    }
}
