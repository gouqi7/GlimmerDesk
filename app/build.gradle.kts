import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Optional local signing config (ignored by git) so every release/update keeps the same certificate
// and overwrites in place while preserving user DataStore and occasions configs on older devices.
val localKeystoreProps = rootProject.file("keystore.properties").takeIf { it.isFile }?.let { file ->
    Properties().apply { FileInputStream(file).use(::load) }
}

android {
    // Keep Kotlin package namespace stable while giving the new app its own permanent applicationId.
    namespace = "app.screenclock"
    compileSdk {
        // API 37 ships as platforms/android-37.0. release(37) resolves that base platform.
        version = release(37)
    }

    defaultConfig {
        applicationId = "app.glimmerdesk"
        minSdk = 26
        targetSdk = 37
        // Always increment versionCode on every update; never change applicationId or signing key
        // once deployed so older devices upgrade in place and reuse saved preferences.
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseStorePath = System.getenv("GD_RELEASE_KEYSTORE")?.takeIf { it.isNotBlank() }
        ?: localKeystoreProps?.getProperty("storeFile")?.takeIf { it.isNotBlank() }
    val releaseSigning = releaseStorePath?.let { path ->
        signingConfigs.create("release") {
            storeFile = file(path)
            storePassword = requireNotNull(
                System.getenv("GD_RELEASE_STORE_PASSWORD") ?: localKeystoreProps?.getProperty("storePassword"),
            )
            keyAlias = System.getenv("GD_RELEASE_KEY_ALIAS")
                ?: localKeystoreProps?.getProperty("keyAlias")
                ?: "glimmerdesk-release"
            keyPassword = requireNotNull(
                System.getenv("GD_RELEASE_KEY_PASSWORD") ?: localKeystoreProps?.getProperty("keyPassword"),
            )
        }
    }

    buildTypes {
        debug {
            // Same applicationId as release: one unified app that upgrades in place.
        }
        release {
            releaseSigning?.let { signingConfig = it }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window.size)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.lunar)
    testImplementation(libs.junit)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
