package app.abrgram

object RuntimeFactory {
    fun create(app: AbrgramApplication): AppRuntime {
        val preferences = app.getSharedPreferences("demo-auth", 0)
        val auth = DemoAuthentication({ ready -> preferences.edit().putBoolean("signed-in", ready).apply() }, preferences.getBoolean("signed-in", false))
        return AppRuntime(auth, DemoRepository(app, app.database.cache(), auth))
    }
}
