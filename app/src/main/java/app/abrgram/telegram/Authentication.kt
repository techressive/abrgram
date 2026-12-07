package app.abrgram.telegram

import kotlinx.coroutines.flow.StateFlow

interface Authentication {
    val authorization: StateFlow<String>
    val connection: StateFlow<Boolean>
    suspend fun authenticate(value: String)
}
