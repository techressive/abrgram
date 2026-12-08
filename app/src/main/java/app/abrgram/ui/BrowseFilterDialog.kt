package app.abrgram.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.abrgram.data.BrowseFilter
import app.abrgram.R

@Composable fun BrowseFilterDialog(current: BrowseFilter, close: () -> Unit, apply: (BrowseFilter) -> Unit) {
    var filter by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.filters)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.filter_type))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to R.string.filter_all, "images" to R.string.images, "videos" to R.string.videos, "audio" to R.string.music, "documents" to R.string.documents, "folders" to R.string.folder).forEach { (key, label) ->
                    FilterChip(selected = filter.type == key, onClick = { filter = filter.copy(type = key) }, label = { Text(stringResource(label)) })
                }
            }
            Text(stringResource(R.string.filter_date))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to R.string.filter_any_date, 7 to R.string.filter_week, 30 to R.string.filter_month, 365 to R.string.filter_year).forEach { (days, label) -> FilterChip(selected = filter.days == days, onClick = { filter = filter.copy(days = days) }, label = { Text(stringResource(label)) }) }
            }
            Text(stringResource(R.string.sort_size))
            Column {
                listOf(Triple(0L, Long.MAX_VALUE, R.string.filter_any_size), Triple(0L, 1024L * 1024, R.string.filter_small), Triple(1024L * 1024, 100L * 1024 * 1024, R.string.filter_medium), Triple(100L * 1024 * 1024, Long.MAX_VALUE, R.string.filter_large)).forEach { (min, max, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = filter.minBytes == min && filter.maxBytes == max, onClick = { filter = filter.copy(minBytes = min, maxBytes = max) }); Text(stringResource(label)) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(filter.favorites, { filter = filter.copy(favorites = it) }); Text(stringResource(R.string.filter_favorites)) }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(filter.offline, { filter = filter.copy(offline = it) }); Text(stringResource(R.string.filter_offline)) }
            TextButton(onClick = { filter = BrowseFilter() }) { Text(stringResource(R.string.filters_reset)) }
        }
    }, confirmButton = { TextButton(onClick = { apply(filter); close() }) { Text(stringResource(R.string.filters_apply)) } }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}
