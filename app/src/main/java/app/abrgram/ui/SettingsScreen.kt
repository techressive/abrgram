package app.abrgram.ui

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalUriHandler
import app.abrgram.BuildConfig
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.abrgram.R
import app.abrgram.data.Preferences
import org.drinkless.tdlib.TdApi

@Composable fun SettingsScreen(vm: MainViewModel, prefs: Preferences) {
    var info by remember { mutableIntStateOf(0) }
    var logout by remember { mutableStateOf(false) }
    var proxy by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    fun openProfile(url: String) { runCatching { uriHandler.openUri(url) }.onFailure { vm.message.value = R.string.error_generic } }
    val name by vm.repository.accountName.collectAsStateWithLifecycle()
    val cacheBytes by vm.cacheBytes.collectAsStateWithLifecycle()
    val phone by vm.repository.accountPhone.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Surface(shape = RoundedCornerShape(22.dp)) { Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(60.dp)) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Person, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary) } }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) { Text(name.ifBlank { stringResource(R.string.account) }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Text(digits(phone, prefs.persianNumbers), style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } }
        SettingGroup(R.string.appearance) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("light" to R.string.light, "dark" to R.string.dark, "system" to R.string.system).forEach { (value, label) -> FilterChip(selected = prefs.theme == value, onClick = { vm.setTheme(value) }, label = { Text(stringResource(label)) }) }
            }
            SwitchRow(R.string.persian_numbers, prefs.persianNumbers) { vm.setFlag("persian", it) }
        }
        SettingGroup(R.string.transfer_settings) {
            Text(stringResource(R.string.parallel_uploads), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..3).forEach { count -> FilterChip(selected = prefs.parallelUploads == count, onClick = { vm.setParallel(count) }, label = { Text(digits(count.toString(), prefs.persianNumbers)) }) }
            }
            SwitchRow(R.string.wifi_only, prefs.wifiOnly) { vm.setFlag("wifi", it) }
            Text(stringResource(R.string.download_location_hint), Modifier.padding(horizontal = 20.dp, vertical = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SettingGroup(R.string.connection_settings) { SheetAction(R.string.connection_settings, Icons.Rounded.VpnKey) { proxy = true } }
        SettingGroup(R.string.device_cache) {
            Text(stringResource(R.string.cache_usage, sizeLabel(cacheBytes, prefs.persianNumbers)), Modifier.padding(20.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(64,128,256,512,1024,2048).forEach { mib -> FilterChip(selected = prefs.cacheMiB == mib, onClick = { vm.setCacheLimit(mib) }, label = { Text(sizeLabel(mib * 1024L * 1024, prefs.persianNumbers)) }) }
            }
            Text(stringResource(R.string.cache_protected), Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.bodySmall)
            SheetAction(R.string.clear_cache, Icons.Rounded.CleaningServices) { vm.clearCache() }
        }
        SettingGroup(R.string.picker_title) { Text(stringResource(R.string.picker_help), Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall) }
        SettingGroup(R.string.about) {
            SheetAction(R.string.help_title, Icons.Rounded.Info) { info = R.string.help_text }
            SheetAction(R.string.privacy, Icons.Rounded.Info) { info = R.string.privacy_text }
            SheetAction(R.string.licenses, Icons.Rounded.Code) { info = R.string.licenses_text }
            SheetAction(R.string.source_code, Icons.Rounded.Code) { openProfile("https://github.com/techressive/abrgram") }
            Text(stringResource(R.string.version, digits(BuildConfig.VERSION_NAME, prefs.persianNumbers)), Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(shape = RoundedCornerShape(18.dp)) { SheetAction(R.string.logout, Icons.AutoMirrored.Rounded.Logout, true) { logout = true } }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(onClick = { openProfile("https://github.com/techressive") }) {
                    Icon(painterResource(R.drawable.ic_github), stringResource(R.string.github_profile), Modifier.size(26.dp))
                }
                IconButton(onClick = { openProfile("https://www.instagram.com/techressive/") }) {
                    Icon(painterResource(R.drawable.ic_instagram), stringResource(R.string.instagram_profile), Modifier.size(26.dp))
                }
            }
            Text(stringResource(R.string.developer_credit), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
    }
    if(info != 0) InfoDialog(when(info) { R.string.licenses_text -> R.string.licenses; R.string.help_text -> R.string.help_title; else -> R.string.privacy }, info) { info = 0 }
    if(logout) AlertDialog(onDismissRequest = { logout = false }, title = { Text(stringResource(R.string.logout)) }, text = { Text(stringResource(R.string.logout_confirm)) }, confirmButton = { TextButton(onClick = { vm.logout(); logout = false }) { Text(stringResource(R.string.logout), color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton(onClick = { logout = false }) { Text(stringResource(R.string.cancel)) } })
    if(proxy) ProxyDialog(vm) { proxy = false }
}
@Composable private fun SettingGroup(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(stringResource(title), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); Surface(shape = RoundedCornerShape(20.dp)) { Column(content = content) } }
}
@Composable private fun SwitchRow(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Switch(checked, change) }
}
@Composable private fun ProxyDialog(vm: MainViewModel, close: () -> Unit) {
    var link by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.connection_settings)) }, text = { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { Text(stringResource(R.string.proxy_help)); OutlinedTextField(link, { link = it }, label = { Text(stringResource(R.string.proxy_link)) }, textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)) } }, confirmButton = { TextButton(onClick = {
        vm.perform {
            val uri = Uri.parse(link.trim()); val scheme = uri.scheme
            require(scheme == "tg" || scheme == "https")
            val kind = if(scheme == "tg") uri.host else { require(uri.host == "t.me"); uri.path?.trim('/') }
            val server = requireNotNull(uri.getQueryParameter("server")); val port = requireNotNull(uri.getQueryParameter("port")).toInt(); require(port in 1..65535)
            val type = when(kind) { "proxy" -> TdApi.ProxyTypeMtproto(requireNotNull(uri.getQueryParameter("secret"))); "socks" -> TdApi.ProxyTypeSocks5(uri.getQueryParameter("user") ?: "", uri.getQueryParameter("pass") ?: ""); else -> error("invalid proxy") }
            vm.app.telegram.request(TdApi.AddProxy(TdApi.Proxy(server, port, type), true, ""))
        }; close()
    }, enabled = link.isNotBlank()) { Text(stringResource(R.string.proxy_enable)) } }, dismissButton = { TextButton(onClick = { vm.perform { vm.app.telegram.request(TdApi.DisableProxy()) }; close() }) { Text(stringResource(R.string.proxy_disable)) } })
}
