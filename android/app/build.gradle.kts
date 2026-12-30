import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val signingProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val signingStoreFile = signingProperties.getProperty("storeFile")?.takeIf { it.isNotBlank() }

if (signingStoreFile != null) {
    val file = rootProject.file(signingStoreFile)
    require(file.isFile) { "keystore.properties menunjuk $file, tetapi berkasnya tidak ada." }
    require(signingProperties.getProperty("storePassword").isNullOrBlank().not()) {
        "keystore.properties harus memuat storePassword."
    }
    require(signingProperties.getProperty("keyAlias").isNullOrBlank().not()) {
        "keystore.properties harus memuat keyAlias."
    }
}

// OAuth client Google tipe Desktop app. Client ID diisi lewat gradle.properties
// `libratamentum.googleClientId=...` atau env LIBRATAMENTUM_GOOGLE_CLIENT_ID.
// Client secret milik app terpasang ikut di APK (diperlukan Google untuk tukar token),
// tetapi tidak disimpan di repo: isi lewat env LIBRATAMENTUM_GOOGLE_CLIENT_SECRET
// atau properti Gradle libratamentum.googleClientSecret.
fun configValue(property: String, env: String): String =
    (project.findProperty(property) as? String)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv(env)?.trim().orEmpty()

fun buildConfigString(value: String): String =
    "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

val googleClientId = configValue("libratamentum.googleClientId", "LIBRATAMENTUM_GOOGLE_CLIENT_ID")
val googleClientSecret = configValue("libratamentum.googleClientSecret", "LIBRATAMENTUM_GOOGLE_CLIENT_SECRET")

android {
    namespace = "id.gydust.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.gydust.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 33
        versionName = "1.7.8"
        buildConfigField("String", "GOOGLE_CLIENT_ID", buildConfigString(googleClientId))
        buildConfigField("String", "GOOGLE_CLIENT_SECRET", buildConfigString(googleClientSecret))
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        // PKCS12 memakai satu kata sandi untuk store dan kunci, jadi keyPassword
        // jatuh ke storePassword bila tidak diisi.
        if (signingStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(signingStoreFile)
                storePassword = signingProperties.getProperty("storePassword")
                keyAlias = signingProperties.getProperty("keyAlias")
                keyPassword = signingProperties.getProperty("keyPassword")?.takeIf { it.isNotBlank() }
                    ?: signingProperties.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Pembaca HTML untuk impor (lisensi MIT).
    implementation("org.jsoup:jsoup:1.18.3")
    // Pembaca teks PDF untuk impor (Apache-2.0). Sampul memakai PdfRenderer bawaan Android.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // OCR lokal gambar: ML Kit Text Recognition v2 model Latin dibundel (lisensi ML Kit, offline).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
