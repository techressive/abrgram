package app.abrgram.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.abrgram.R
import app.abrgram.data.Preferences
import app.abrgram.data.Transfer
import app.abrgram.transfer.UploadProgress
import app.abrgram.transfer.canCancelUpload

@Composable fun TransferRow(transfer: Transfer, live: UploadProgress?, prefs: Preferences, retry: () -> Unit, cancel: () -> Unit, pause: () -> Unit, resume: () -> Unit, move: (Int) -> Unit) {
    val active = transfer.status == "running"
    val progress = live?.takeIf { active }
    val percent = progress?.percent ?: transfer.progress.coerceIn(0, 100)
    val phase = progress?.phase
    val status = when(transfer.status) {
        "failed" -> R.string.transfer_failed
        "cancelled" -> R.string.transfer_cancelled
        "complete" -> R.string.transfer_complete
        "queued", "scheduled" -> R.string.transfer_queued
        "paused" -> R.string.transfer_paused
        "running" -> when(phase) {
            "preparing", null -> R.string.transfer_preparing
            "confirming" -> R.string.transfer_confirming
            else -> R.string.transfer_running
        }
        else -> R.string.transfer_waiting
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(transfer.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            if(transfer.status == "paused") IconButton(onClick = resume) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.resume)) }
            else if(canCancelUpload(transfer.status, maxOf(transfer.progress, percent), phase)) IconButton(onClick = pause) { Icon(Icons.Rounded.Pause, stringResource(R.string.pause)) }
            if(canCancelUpload(transfer.status, maxOf(transfer.progress, percent), phase)) IconButton(onClick = cancel) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) }
            if(transfer.status in listOf("failed", "cancelled")) IconButton(onClick = retry) { Icon(Icons.Rounded.Refresh, stringResource(R.string.retry)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(status), style = MaterialTheme.typography.bodySmall)
            Text(digits("$percent%", prefs.persianNumbers), style = MaterialTheme.typography.bodySmall)
        }
        if(active && (phase == null || phase == "preparing")) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { progress?.fraction ?: percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
        if(progress != null && phase != "preparing") {
            Text(stringResource(R.string.transfer_amount, sizeLabel(progress.uploaded, prefs.persianNumbers), sizeLabel(progress.total, prefs.persianNumbers)),
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
            if(phase == "uploading") {
                Text(stringResource(R.string.transfer_speed, sizeLabel(progress.bytesPerSecond, prefs.persianNumbers)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                progress.remainingSeconds?.let { seconds ->
                    val duration = listOf(seconds / 3600, seconds / 60 % 60, seconds % 60).joinToString(":") { it.toString().padStart(2, '0') }
                    Text(stringResource(R.string.transfer_eta, digits(duration, prefs.persianNumbers)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else if(transfer.size > 0) {
            Text(stringResource(R.string.file_size, sizeLabel(transfer.size, prefs.persianNumbers)), style = MaterialTheme.typography.bodySmall)
        }
        if(transfer.status == "queued") Row {
            IconButton(onClick = { move(-1) }) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.queue_earlier)) }
            IconButton(onClick = { move(1) }) { Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.queue_later)) }
        }
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}
