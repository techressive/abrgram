package app.abrgram.ui

enum class EntryScreen { Restoring, Cloud, Welcome, Login }

fun entryScreen(authorization: String, started: Boolean): EntryScreen = when {
    authorization == "starting" -> EntryScreen.Restoring
    authorization == "ready" -> EntryScreen.Cloud
    !started && authorization in setOf("phone", "unconfigured") -> EntryScreen.Welcome
    else -> EntryScreen.Login
}
