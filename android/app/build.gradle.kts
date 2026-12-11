import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val beeLocal = Properties().apply {
    val file = rootProject.file("bee.local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
// Firma de la versión release: android/keystore.properties (no se versiona; ver keystore.properties.example).
val releaseSigning = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun beeValue(name: String): String = "\"" + beeLocal.getProperty(name, "")
    .replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.apivance.monitor"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.apivance.monitor"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.0"
        buildConfigField("String", "SUPABASE_URL", beeValue("supabase.url"))
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", beeValue("supabase.publishableKey"))
        buildConfigField("String", "BEE_DEVICE_ID", beeValue("bee.deviceId"))
        buildConfigField("String", "BEE_VIEWER_TOKEN", beeValue("bee.viewerToken"))
    }

    signingConfigs {
        if (releaseSigning.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
