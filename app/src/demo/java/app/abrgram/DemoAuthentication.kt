package app.abrgram

import app.abrgram.telegram.Authentication
import kotlinx.coroutines.flow.MutableStateFlow

/** Compiled exclusively into the demo variant. No phone/code is validated or transmitted. */
class DemoAuthentication(private val onSignedIn: (Boolean) -> Unit = {}, signedIn: Boolean = false): Authentication {
    override val authorization = MutableStateFlow(if(signedIn) "ready" else "phone")
    override val connection = MutableStateFlow(true)
    override suspend fun authenticate(value: String) {
        when(authorization.value) {
            "phone" -> authorization.value = "code"
            "code" -> { onSignedIn(true); authorization.value = "ready" }
        }
    }
    fun logout() { onSignedIn(false); authorization.value = "phone" }
}
