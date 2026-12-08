@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.abrgram.ui

import android.Manifest
import android.os.Build
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.abrgram.R
import app.abrgram.data.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import java.util.Locale

@Composable fun AbrgramApp(vm: MainViewModel) {
    val preferences by vm.preferences.collectAsStateWithLifecycle()
    AbrgramTheme(preferences.theme) {
        val auth by vm.auth.collectAsStateWithLifecycle()
        var started by rememberSaveable { mutableStateOf(false) }
        val busy by vm.busy.collectAsStateWithLifecycle()
        val message by vm.message.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }
        val notice = message?.let { stringResource(it) }
        LaunchedEffect(notice) { notice?.let { snackbar.showSnackbar(it); vm.message.value = null } }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when(entryScreen(auth, started)) {
                EntryScreen.Cloud -> CloudShell(vm, preferences, snackbar)
                EntryScreen.Restoring -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        Icon(Icons.Rounded.Cloud, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }
                else -> Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background) { padding ->
                    if(entryScreen(auth, started) == EntryScreen.Welcome) Welcome(Modifier.padding(padding)) { started = true }
                    else Login(auth, busy, Modifier.padding(padding), vm::login)
                }
            }
        }
    }
}

@Composable fun Welcome(modifier: Modifier, start: () -> Unit) {
    var privacy by remember { mutableStateOf(false) }
    val logo = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val copy = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        coroutineScope {
            launch { logo.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
            launch { delay(120); title.animateTo(1f, tween(550, easing = FastOutSlowInEasing)) }
            launch { delay(240); copy.animateTo(1f, tween(550, easing = FastOutSlowInEasing)) }
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.brand_latin), Modifier.graphicsLayer { alpha = title.value }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, letterSpacing = 4.sp)
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(200.dp).graphicsLayer {
            alpha = logo.value
            scaleX = .9f + .1f * logo.value; scaleY = scaleX
            translationY = (1f - logo.value) * 20.dp.toPx()
            rotationZ = -4f * (1f - logo.value)
        }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(192.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape))
            Box(Modifier.offset(x = (-65).dp, y = 55.dp).size(28.dp).background(MaterialTheme.colorScheme.surface, CircleShape))
            Icon(Icons.Rounded.Cloud, null, Modifier.size(158.dp), tint = MaterialTheme.colorScheme.primary)
            Surface(Modifier.offset(x = (-49).dp, y = 35.dp).size(62.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary) }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.app_name), Modifier.graphicsLayer { alpha = title.value; translationY = (1f - title.value) * 12.dp.toPx() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.graphicsLayer { alpha = copy.value; translationY = (1f - copy.value) * 12.dp.toPx() }, horizontalAlignment = Alignment.CenterHorizontally) {
        BrandTagline(MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.welcome_description), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, lineHeight = 29.sp)
        }
        Spacer(Modifier.height(24.dp))
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = start, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(18.dp)) {
            Text(stringResource(R.string.lets_go)); Spacer(Modifier.width(10.dp)); Icon(Icons.AutoMirrored.Rounded.ArrowForward, null)
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.telegram_note), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { privacy = true }) { Text(stringResource(R.string.privacy)) }
        Spacer(Modifier.height(24.dp))
    }
    if(privacy) InfoDialog(R.string.privacy, R.string.privacy_text) { privacy = false }
}

@Composable private fun Login(auth: String, busy: Boolean, modifier: Modifier, submit: (String) -> Unit) {
    var value by remember(auth) { mutableStateOf(if(auth == "phone") "+98" else "") }
    val label = when(auth) { "code" -> R.string.code; "password" -> R.string.password; "email" -> R.string.email; "emailCode" -> R.string.email_code; else -> R.string.phone }
    val hint = when(auth) { "code" -> R.string.code_hint; "password" -> R.string.password_hint; "email" -> R.string.email_hint; "emailCode" -> R.string.email_code_hint; else -> R.string.connect_description }
    val canInput = auth in listOf("phone", "code", "password", "email", "emailCode")
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(28.dp)) {
        Spacer(Modifier.height(38.dp))
        Icon(Icons.Rounded.Cloud, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(34.dp))
        Text(stringResource(R.string.connect_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, lineHeight = 28.sp)
        Spacer(Modifier.height(30.dp))
        if(canInput) {
            OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = if(auth == "password") TextDirection.Content else TextDirection.Ltr),
                shape = RoundedCornerShape(16.dp), visualTransformation = if(auth == "password") PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = when(auth) { "password" -> KeyboardType.Password; "email" -> KeyboardType.Email; "phone" -> KeyboardType.Phone; else -> KeyboardType.NumberPassword }))
            Spacer(Modifier.height(24.dp))
            Button(onClick = { val input = value; value = ""; submit(input) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = !busy && value.isNotBlank(), shape = RoundedCornerShape(16.dp)) {
                if(busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text(stringResource(R.string.continue_action))
            }
        } else {
            if(auth == "starting") LinearProgressIndicator(Modifier.fillMaxWidth())
            else Text(stringResource(if(auth == "unconfigured") R.string.build_unconfigured else R.string.unsupported_auth), color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.telegram_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun CloudShell(vm: MainViewModel, prefs: Preferences, snackbar: SnackbarHostState) {
    val all by vm.nodes.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val connectionStatus by vm.connectionStatus.collectAsStateWithLifecycle()
    val syncing by vm.repository.syncing.collectAsStateWithLifecycle()
    val conflicts by vm.repository.conflicts.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val transfers by vm.transfers.collectAsStateWithLifecycle()
    val transferProgress by vm.transferProgress.collectAsStateWithLifecycle()
    val offline by vm.offline.collectAsStateWithLifecycle()
    val pins by vm.offlinePins.collectAsStateWithLifecycle()
    val queueBusy by vm.busy.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var parent by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var add by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<Node?>(null) }
    var actions by remember { mutableStateOf<Node?>(null) }
    var details by remember { mutableStateOf<Node?>(null) }
    var preview by remember { mutableStateOf<Node?>(null) }
    var download by remember { mutableStateOf<Node?>(null) }
    var moving by remember { mutableStateOf<List<Node>>(emptyList()) }
    var copying by remember { mutableStateOf(false) }
    var browseFilter by remember { mutableStateOf(BrowseFilter()) }
    var filtersOpen by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var transferSheet by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<List<Node>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if(it.isNotEmpty()) { vm.upload(it, parent); transferSheet = true } }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { if(it.isNotEmpty()) { vm.upload(it, parent); transferSheet = true } }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let { vm.uploadFolder(it, parent); transferSheet = true } }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> val node = download; if(uri != null && node != null) vm.download(node, uri); download = null }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun open(node: Node) { if(selected.isNotEmpty()) selected = if(node.id in selected) selected - node.id else selected + node.id else if(node.folder) { parent = node.id; filter = 0; tab = 1 } else preview = node }
    fun shortcut(value: Int) { filter = value; parent = null; tab = 1; query = ""; search = false }
    val visible = remember(all, parent, filter, query, prefs.sort, offline, pins, browseFilter) {
        val result = all.filter { node ->
            val hidden = hidden(node, all)
            val match = when {
                query.isNotBlank() -> !hidden && normalized(node.name).contains(normalized(query))
                filter == R.string.trash -> node.trashed
                hidden -> false
                filter == R.string.favorites -> node.favorite
                filter == R.string.offline -> offline.any { it.id == node.id } || pins.any { it.id == node.id }
                filter == R.string.recent -> !node.folder
                filter != 0 -> !node.folder && category(node) == filter
                else -> node.parent == parent
            }
            match && browseFilter.matches(node, offline.map { it.id }.toSet())
        }
        val key = prefs.sort.removeSuffix("_desc")
        val comparator = when(key) { "date" -> compareBy<Node> { it.modified }; "size" -> compareBy { it.size }; "type" -> compareBy { it.mime }; else -> compareBy { normalized(it.name) } }
        result.sortedWith(compareByDescending<Node> { it.folder }.then(if(prefs.sort.endsWith("_desc") || filter == R.string.recent) comparator.reversed() else comparator))
    }
    val title = if(filter != 0) stringResource(filter) else all.firstOrNull { it.id == parent }?.name ?: stringResource(R.string.my_files)
    BackHandler(enabled = selected.isNotEmpty() || search || parent != null || filter != 0 || tab != 0) {
        when { selected.isNotEmpty() -> selected = emptySet(); search -> { search = false; query = "" }; parent != null -> parent = all.firstOrNull { it.id == parent }?.parent; filter != 0 -> filter = 0; else -> tab = 0 }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                listOf(R.string.home to Icons.Rounded.Home, R.string.files to Icons.Rounded.Folder, R.string.settings to Icons.Rounded.Settings).forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(selected = tab == index, onClick = { tab = index; selected = emptySet(); if(index == 1) { filter = 0; parent = null } }, icon = { Icon(icon, null) }, label = { Text(stringResource(label)) }, colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer))
                }
            }
        }, floatingActionButton = {
            if(tab < 2 && filter != R.string.trash) FloatingActionButton(onClick = { add = true }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shape = RoundedCornerShape(20.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.add), Modifier.size(30.dp)) }
        }, topBar = {
            if(tab == 0) TopAppBar(title = { Column { Text(stringResource(R.string.brand_persian), fontWeight = FontWeight.Bold); Text(stringResource(R.string.brand_latin), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 2.sp) } },
                navigationIcon = { Box(Modifier.padding(start = 16.dp, end = 8.dp).size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Cloud, null, tint = MaterialTheme.colorScheme.primary) } },
                actions = { IconButton(onClick = { tab = 1; search = true }) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
            else TopAppBar(title = {
                if(selected.isNotEmpty()) Text(stringResource(R.string.selected_count, digits(selected.size.toString(), prefs.persianNumbers)))
                else if(search && tab == 1) TextField(query, { query = it }, singleLine = true, placeholder = { Text(stringResource(R.string.search)) }, colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
                else Text(if(tab == 2) stringResource(R.string.settings) else title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
            }, navigationIcon = {
                if(tab == 1 && (parent != null || filter != 0 || search || selected.isNotEmpty())) IconButton(onClick = { when { selected.isNotEmpty() -> selected = emptySet(); search -> { search = false; query = "" }; parent != null -> parent = all.firstOrNull { it.id == parent }?.parent; else -> filter = 0 } }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
            }, actions = {
                if(tab == 1) {
                    if(selected.isNotEmpty()) {
                        IconButton(onClick = { deleting = all.filter { it.id in selected } }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete)) }
                        IconButton(onClick = { moving = all.filter { it.id in selected }; copying = false }) { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, stringResource(R.string.move)) }
                        IconButton(onClick = { selected = visible.map { it.id }.toSet() }) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
                    } else {
                        IconButton(onClick = { search = !search }) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) }
                        IconButton(onClick = { vm.setFlag("grid", !prefs.grid) }) { Icon(if(prefs.grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, stringResource(if(prefs.grid) R.string.list else R.string.grid)) }
                        TextButton(onClick = { filtersOpen = true }) { Text(stringResource(R.string.filters) + if(browseFilter.active) " •" else "") }
                        IconButton(onClick = { sorting = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.sort)) }
                    }
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
                if(!connected) AssistChip(onClick = vm::refresh, label = { Text(stringResource(when(connectionStatus) { "offline" -> R.string.offline_banner; "updating" -> R.string.connection_updating; else -> R.string.connecting }), style = MaterialTheme.typography.bodySmall) }, leadingIcon = { Icon(Icons.Rounded.CloudOff, null, Modifier.size(18.dp)) }, modifier = Modifier.padding(horizontal = 20.dp))
            if(syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
            downloads.values.forEach { download ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(download.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    val label = when(download.phase) { "verifying" -> R.string.download_verifying; "saving" -> R.string.download_saving; "waiting" -> R.string.download_waiting; else -> R.string.download_running }
                    Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
                    if(download.phase in listOf("waiting", "verifying") || download.total <= 0) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else {
                        val fraction = (download.done.toDouble() / download.total).coerceIn(0.0, 1.0).toFloat()
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        Text(digits("${(fraction * 100).toInt()}%", prefs.persianNumbers) + " · " + sizeLabel(download.done, prefs.persianNumbers) + " / " + sizeLabel(download.total, prefs.persianNumbers), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if(conflicts > 0) Text(stringResource(R.string.conflict_notice), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            val active = transfers.count { it.status != "complete" }
            if(active > 0) TextButton(onClick = { transferSheet = true }, modifier = Modifier.padding(horizontal = 12.dp)) { Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.transfers) + " · " + digits(active.toString(), prefs.persianNumbers)) }
            when(tab) {
                0 -> HomeScreen(all.filterNot { hidden(it, all) }, prefs, { shortcut(it) }, { open(it) }, { actions = it }, { add = true })
                2 -> SettingsScreen(vm, prefs)
                else -> {
                    if(parent != null && query.isBlank()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { parent = null }) { Text(stringResource(R.string.root)) }
                        val ancestry = mutableListOf<Node>(); var current = all.firstOrNull { it.id == parent }; val visited = mutableSetOf<String>()
                        while(current != null && visited.add(current.id)) { ancestry.add(0, current); current = all.firstOrNull { it.id == current?.parent } }
                        ancestry.forEach { node -> Icon(Icons.Rounded.KeyboardArrowLeft, null, Modifier.size(16.dp)); TextButton(onClick = { parent = node.id }) { Text(node.name) } }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.items_count, digits(visible.size.toString(), prefs.persianNumbers)), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton(onClick = vm::refresh) { Icon(Icons.Rounded.Refresh, stringResource(R.string.refresh), Modifier.size(20.dp)) }
                    }
                    if(visible.isEmpty()) EmptyState(if(query.isNotBlank()) R.string.no_results else when(filter) { R.string.favorites -> R.string.empty_favorites; R.string.trash -> R.string.empty_trash; R.string.offline -> R.string.empty_offline; else -> if(parent == null) R.string.empty_title else R.string.empty_folder }, if(query.isNotBlank()) R.string.no_results_hint else R.string.empty_description, action = if(filter == R.string.trash || query.isNotBlank()) null else ({ add = true }))
                    else if(prefs.grid) LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(visible, key = { it.id }) { node -> FileTile(node, prefs, node.id in selected, { open(node) }, { selected = selected + node.id }, { actions = node }) }
                    } else LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        items(visible, key = { it.id }) { node -> FileRow(node, prefs, node.id in selected, offline.any { it.id == node.id } || pins.any { it.id == node.id && it.status == "available" }, { open(node) }, { selected = selected + node.id }, { actions = node }) }
                    }
                }
            }
        }
    }
    if(add) ModalBottomSheet(onDismissRequest = { add = false }, containerColor = MaterialTheme.colorScheme.surface) {
        Text(stringResource(R.string.add), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        SheetAction(R.string.upload_file, Icons.Rounded.UploadFile) { add = false; if(Build.VERSION.SDK_INT >= 33) notification.launch(Manifest.permission.POST_NOTIFICATIONS); filePicker.launch(arrayOf("*/*")) }
        SheetAction(R.string.upload_media, Icons.Rounded.PhotoLibrary) { add = false; photoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
        SheetAction(R.string.upload_folder, Icons.Rounded.DriveFolderUpload) { add = false; folderPicker.launch(null) }
        SheetAction(R.string.new_folder, Icons.Rounded.CreateNewFolder) { add = false; naming = true }
        Spacer(Modifier.height(24.dp))
    }
    if(naming) NameDialog(R.string.new_folder, "", { naming = false }) { vm.createFolder(it, parent); naming = false }
    rename?.let { node -> NameDialog(R.string.rename, node.name, { rename = null }) { vm.rename(node, it); rename = null } }
    actions?.let { node -> ModalBottomSheet(onDismissRequest = { actions = null }, containerColor = MaterialTheme.colorScheme.surface) {
        Text(node.name, Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2)
        if(node.trashed) SheetAction(R.string.restore, Icons.Rounded.Restore) { vm.restore(node); actions = null }
        else {
            if(!node.folder) {
                SheetAction(R.string.download, Icons.Rounded.Download) { actions = null; download = node; saver.launch(node.name) }
                SheetAction(R.string.share, Icons.Rounded.Share) { actions = null; vm.perform { vm.repository.acquireContent(node).use { shareFile(context, it.file, node) } } }
            }
            val pinned = pins.any { it.id == node.id }
            SheetAction(if(pinned) R.string.remove_offline else R.string.save_offline, Icons.Rounded.OfflinePin) { if(pinned) vm.removeOffline(node) else vm.saveOffline(node); actions = null }
            pins.firstOrNull { it.id == node.id }?.let { pin ->
                Text(stringResource(when(pin.status) { "available" -> R.string.offline_ready; "syncing" -> R.string.offline_sync; "missing" -> R.string.offline_missing; "waiting" -> R.string.offline_waiting; else -> R.string.offline_queued }), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall)
                if(pin.total > 0) Text(stringResource(R.string.offline_progress, digits(pin.done.toString(), prefs.persianNumbers), digits(pin.total.toString(), prefs.persianNumbers)), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall)
            }
            SheetAction(R.string.rename, Icons.Rounded.Edit) { actions = null; rename = node }
            SheetAction(R.string.move, Icons.AutoMirrored.Rounded.DriveFileMove) { actions = null; moving = listOf(node); copying = false }
            SheetAction(R.string.copy, Icons.Rounded.ContentCopy) { actions = null; moving = listOf(node); copying = true }
            SheetAction(if(node.favorite) R.string.favorite_remove else R.string.favorite_add, Icons.Rounded.StarOutline) { vm.favorite(node); actions = null }
            SheetAction(R.string.details, Icons.Rounded.Info) { actions = null; details = node }
            SheetAction(R.string.delete, Icons.Rounded.DeleteOutline, true) { actions = null; deleting = listOf(node) }
        }
        Spacer(Modifier.height(24.dp))
    } }
    details?.let { node -> AlertDialog(onDismissRequest = { details = null }, title = { Text(node.name) }, text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.file_size, sizeLabel(node.size, prefs.persianNumbers))); Text(stringResource(R.string.file_type, if(node.folder) stringResource(R.string.folder) else node.mime)); Text(stringResource(R.string.modified, dateLabel(node.modified, prefs.persianNumbers))) } }, confirmButton = { TextButton(onClick = { details = null }) { Text(stringResource(R.string.close)) } }) }
    if(moving.isNotEmpty()) DestinationDialog(all.filter { it.folder && !hidden(it, all) }, copying, { moving = emptyList() }) { target -> vm.move(moving, target, copying); moving = emptyList(); selected = emptySet() }
    if(deleting.isNotEmpty()) AlertDialog(onDismissRequest = { deleting = emptyList() }, title = { Text(stringResource(R.string.delete)) }, text = { Text(stringResource(R.string.delete_confirm)) }, confirmButton = { TextButton(onClick = { vm.trash(deleting); deleting = emptyList(); selected = emptySet() }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton(onClick = { deleting = emptyList() }) { Text(stringResource(R.string.cancel)) } })
    if(filtersOpen) BrowseFilterDialog(browseFilter, { filtersOpen = false }) { browseFilter = it }
    if(sorting) ModalBottomSheet(onDismissRequest = { sorting = false }) {
        Text(stringResource(R.string.sort), Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
        listOf("name" to R.string.sort_name, "date" to R.string.sort_date, "size" to R.string.sort_size, "type" to R.string.sort_type).forEach { (key, label) ->
            Row(Modifier.fillMaxWidth().clickable { vm.sort(key + if(prefs.sort.endsWith("_desc")) "_desc" else ""); sorting = false }.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(prefs.sort.removeSuffix("_desc") == key, onClick = null); Text(stringResource(label), Modifier.padding(12.dp)) }
        }
        Row(Modifier.fillMaxWidth().clickable { vm.sort(if(prefs.sort.endsWith("_desc")) prefs.sort.removeSuffix("_desc") else prefs.sort + "_desc") }.padding(24.dp), verticalAlignment = Alignment.CenterVertically) { Switch(prefs.sort.endsWith("_desc"), onCheckedChange = null); Text(stringResource(R.string.descending), Modifier.padding(12.dp)) }
        Spacer(Modifier.height(24.dp))
    }
    if(transferSheet) ModalBottomSheet(onDismissRequest = { transferSheet = false }) {
        Text(stringResource(R.string.transfers), Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Triple("pause", R.string.pause_all, Icons.Rounded.PauseCircle), Triple("resume", R.string.resume_all, Icons.Rounded.PlayCircle), Triple("retry", R.string.retry_failed, Icons.Rounded.Refresh), Triple("cancel", R.string.cancel_all, Icons.Rounded.Cancel)).forEach { (action, label, icon) -> IconButton(enabled = !queueBusy, onClick = { vm.queueAction(action) }) { Icon(icon, stringResource(label)) } }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) { items(transfers.filter { it.status != "complete" }, key = { it.id }) { transfer ->
            TransferRow(transfer, transferProgress[transfer.id], prefs, retry = { vm.retry(transfer) }, cancel = { vm.cancelUpload(transfer) }, pause = { vm.pauseUpload(transfer) }, resume = { vm.resumeUpload(transfer) }, move = { vm.moveUpload(transfer, it) })
        } }
    }
    preview?.let { PreviewDialog(it, vm, { preview = null }) }
}

@Composable fun SheetAction(label: Int, icon: ImageVector, destructive: Boolean = false, action: () -> Unit) {
    ListItem(headlineContent = { Text(stringResource(label), color = if(destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }, leadingContent = { Icon(icon, null, tint = if(destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }, modifier = Modifier.clickable(onClick = action).heightIn(min = 56.dp), colors = ListItemDefaults.colors(containerColor = Color.Transparent))
}
@Composable fun NameDialog(title: Int, initial: String, close: () -> Unit, save: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(title)) }, text = { OutlinedTextField(text, { text = it }, label = { Text(stringResource(if(initial.isBlank()) R.string.folder_name else R.string.new_name)) }, singleLine = true) }, confirmButton = { TextButton(onClick = { save(text) }, enabled = text.isNotBlank()) { Text(stringResource(if(initial.isBlank()) R.string.create else R.string.confirm)) } }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}
@Composable fun InfoDialog(title: Int, body: Int, close: () -> Unit) { AlertDialog(onDismissRequest = close, title = { Text(stringResource(title)) }, text = { Text(stringResource(body), Modifier.verticalScroll(rememberScrollState()), lineHeight = 27.sp) }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } }) }
@Composable private fun DestinationDialog(folders: List<Node>, copy: Boolean, close: () -> Unit, choose: (String?) -> Unit) {
    var parent by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.pick_destination)) }, text = {
        Column { Text(folders.firstOrNull { it.id == parent }?.name ?: stringResource(R.string.root), style = MaterialTheme.typography.titleMedium)
            if(parent != null) TextButton(onClick = { parent = folders.firstOrNull { it.id == parent }?.parent }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null); Text(stringResource(R.string.back)) }
            LazyColumn(Modifier.heightIn(max = 320.dp)) { items(folders.filter { it.parent == parent }, key = { it.id }) { folder -> ListItem(headlineContent = { Text(folder.name) }, leadingContent = { Icon(Icons.Rounded.Folder, null, tint = Color(0xFFE6AC3D)) }, modifier = Modifier.clickable { parent = folder.id }) } }
        }
    }, confirmButton = { TextButton(onClick = { choose(parent) }) { Text(stringResource(if(copy) R.string.copy_here else R.string.move_here)) } }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}
@Composable fun BrandTagline(style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.welcome_title), Modifier.weight(1f, fill = false), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
            Text(stringResource(R.string.free_badge), Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable fun sizeLabel(bytes: Long, persian: Boolean): String {
    val units = listOf(R.string.bytes, R.string.kilobytes, R.string.megabytes, R.string.gigabytes)
    var count = bytes.toDouble(); var unit = 0
    while(count >= 1024 && unit < units.lastIndex) { count /= 1024; unit++ }
    return digits(if(unit == 0) bytes.toString() else String.format(Locale.US, "%.1f", count), persian) + " " + stringResource(units[unit])
}
fun dateLabel(time: Long, persian: Boolean): String {
    val calendar = android.icu.util.Calendar.getInstance(android.icu.util.ULocale("fa_IR@calendar=persian")).apply { timeInMillis = time }
    val text = "${calendar.get(android.icu.util.Calendar.YEAR)}/${calendar.get(android.icu.util.Calendar.MONTH) + 1}/${calendar.get(android.icu.util.Calendar.DAY_OF_MONTH)}"
    return digits(text, persian)
}
