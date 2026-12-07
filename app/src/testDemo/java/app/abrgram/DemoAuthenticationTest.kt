package app.abrgram

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DemoAuthenticationTest {
    @Test fun arbitraryTextNumberAndCodeOpenTheInterface() = runTest {
        val auth = DemoAuthentication()
        assertEquals("phone", auth.authorization.value)
        auth.authenticate("not-a-phone")
        assertEquals("code", auth.authorization.value)
        auth.authenticate("anything at all")
        assertEquals("ready", auth.authorization.value)
    }
    @Test fun logoutReturnsToPhoneWithoutTelegram() = runTest {
        val auth = DemoAuthentication(signedIn = true)
        auth.logout()
        assertEquals("phone", auth.authorization.value)
    }
}
