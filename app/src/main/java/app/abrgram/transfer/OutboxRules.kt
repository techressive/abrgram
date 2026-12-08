package app.abrgram.transfer

import app.abrgram.data.Transfer

fun stoppedCaptions(rows: List<Transfer>, session: Long): Set<String> = rows.filter { it.session == session && it.status in setOf("paused", "cancelled") && it.progress < 100 }.map { "ABRGRAM_FILE_${it.id}" }.toSet()
fun shouldRemovePendingUpload(caption: String, hasSendingState: Boolean, stopped: Set<String>) = hasSendingState && caption in stopped
