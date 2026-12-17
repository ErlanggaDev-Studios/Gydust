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

android {
    namespace = "id.libratamentum.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.libratamentum.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "1.4.4"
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
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
