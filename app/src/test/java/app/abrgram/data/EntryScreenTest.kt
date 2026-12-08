package app.abrgram.data

import app.abrgram.ui.EntryScreen
import app.abrgram.ui.entryScreen
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryScreenTest {
    @Test fun restoringSessionNeverShowsOnboarding() {
        for(started in listOf(false, true)) {
            assertEquals(EntryScreen.Restoring, entryScreen("starting", started))
            assertEquals(EntryScreen.Cloud, entryScreen("ready", started))
        }
    }

    @Test fun freshLoginCanEnterWelcomeThenPhoneForm() {
        assertEquals(EntryScreen.Welcome, entryScreen("phone", false))
        assertEquals(EntryScreen.Login, entryScreen("phone", true))
    }

    @Test fun restoredVerificationAndErrorsBypassWelcome() {
        for(auth in listOf("code", "password", "email", "emailCode", "failed", "unsupported")) {
            assertEquals(auth, EntryScreen.Login, entryScreen(auth, false))
        }
    }
}
