package app.abrgram.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore("settings")
data class Preferences(val theme: String = "system", val persianNumbers: Boolean = true, val grid: Boolean = false, val wifiOnly: Boolean = false, val sort: String = "name")
class Settings(private val context: Context) {
    val flow = context.settingsStore.data.map { p -> Preferences(p[stringPreferencesKey("theme")] ?: "system", p[booleanPreferencesKey("persian")] ?: true, p[booleanPreferencesKey("grid")] ?: false, p[booleanPreferencesKey("wifi")] ?: false, p[stringPreferencesKey("sort")] ?: "name") }
    suspend fun text(key: String, value: String) { context.settingsStore.edit { it[stringPreferencesKey(key)] = value } }
    suspend fun flag(key: String, value: Boolean) { context.settingsStore.edit { it[booleanPreferencesKey(key)] = value } }
}
