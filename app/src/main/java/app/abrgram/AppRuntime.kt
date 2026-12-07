package app.abrgram

import app.abrgram.data.CloudRepository
import app.abrgram.telegram.Authentication

data class AppRuntime(val authentication: Authentication, val repository: CloudRepository)
