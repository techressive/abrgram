package app.abrgram.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore("settings")
data class Preferences(val theme: String = "system", val persianNumbers: Boolean = true, val grid: Boolean = false, val wifiOnly: Boolean = false, val sort: String = "name", val parallelUploads: Int = 2, val cacheMiB: Int = 256)
class Settings(private val context: Context) {
    val flow = context.settingsStore.data.map { p -> Preferences(p[stringPreferencesKey("theme")] ?: "system", p[booleanPreferencesKey("persian")] ?: true, p[booleanPreferencesKey("grid")] ?: false, p[booleanPreferencesKey("wifi")] ?: false, p[stringPreferencesKey("sort")] ?: "name", (p[intPreferencesKey("parallel")] ?: 2).coerceIn(1,3), (p[intPreferencesKey("cache_mib")] ?: 256).coerceIn(64,2048)) }
    suspend fun number(key: String, value: Int) { context.settingsStore.edit { it[intPreferencesKey(key)] = value } }
    suspend fun text(key: String, value: String) { context.settingsStore.edit { it[stringPreferencesKey(key)] = value } }
    suspend fun flag(key: String, value: Boolean) { context.settingsStore.edit { it[booleanPreferencesKey(key)] = value } }
}
