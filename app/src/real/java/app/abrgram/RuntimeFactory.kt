package app.abrgram

import app.abrgram.data.CloudRepository
import app.abrgram.telegram.TelegramClient

object RuntimeFactory {
    fun create(app: AbrgramApplication): AppRuntime {
        val client = TelegramClient(app, app.scope)
        return AppRuntime(client, CloudRepository(app, client, app.database.cache()))
    }
}
