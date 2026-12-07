import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}
val local = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun setting(key: String) = System.getenv(key) ?: local.getProperty(key, "")
android {
    namespace = "app.abrgram"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.abrgram"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("boolean", "INTERFACE_DEMO", "false")
        buildConfigField("int", "TELEGRAM_API_ID", setting("TELEGRAM_API_ID").toIntOrNull()?.toString() ?: "0")
        buildConfigField("String", "TELEGRAM_API_HASH", "\"${setting("TELEGRAM_API_HASH").replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    signingConfigs {
        create("release") {
            if (setting("SIGNING_STORE_FILE").isNotBlank()) {
                storeFile = file(setting("SIGNING_STORE_FILE"))
                storePassword = setting("SIGNING_STORE_PASSWORD")
                keyAlias = setting("SIGNING_KEY_ALIAS")
                keyPassword = setting("SIGNING_KEY_PASSWORD")
            }
        }
    }
    sourceSets {
        getByName("debug").java.srcDir("src/real/java")
        getByName("release").java.srcDir("src/real/java")
    }
    buildTypes {
        create("demo") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "INTERFACE_DEMO", "true")
            buildConfigField("int", "TELEGRAM_API_ID", "0")
            buildConfigField("String", "TELEGRAM_API_HASH", "\"\"")
        }
        release { isMinifyEnabled = true; isShrinkResources = true; signingConfig = signingConfigs.getByName("release"); proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.activity:activity-compose:1.12.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    add("demoImplementation", "androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")
    implementation("androidx.datastore:datastore-preferences:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("io.github.tdlib-android:core:0.1.1")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("androidx.media3:media3-exoplayer:1.9.0")
    implementation("androidx.media3:media3-ui:1.9.0")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.biometric:biometric:1.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

// Telegram application identity is configured once by the publisher, never by users.
val telegramApiId = setting("TELEGRAM_API_ID").toIntOrNull() ?: 0
val telegramApiHash = setting("TELEGRAM_API_HASH")
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        check(telegramApiId > 0 && telegramApiHash.matches(Regex("[a-fA-F0-9]{32}"))) {
            "Abrgram publisher setup required: configure TELEGRAM_API_ID and TELEGRAM_API_HASH before releasing. End users must never be asked to obtain Telegram API credentials."
        }
    }
}
