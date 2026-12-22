import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}


// Public Firebase client key for the dev project. Kept out of git: set analo.firebase.apiKey in local.properties
// or the ANALO_FIREBASE_API_KEY environment variable. Empty means the account feature is reported as not configured.
val localProps = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
val firebaseApiKey: String = localProps.getProperty("analo.firebase.apiKey") ?: System.getenv("ANALO_FIREBASE_API_KEY") ?: ""
val authBaseOverride: String = localProps.getProperty("analo.firebase.authBase") ?: ""
val firebaseProjectId: String = localProps.getProperty("analo.firebase.projectId") ?: System.getenv("ANALO_FIREBASE_PROJECT_ID") ?: ""
val firestoreBaseOverride: String = localProps.getProperty("analo.firebase.firestoreBase") ?: ""

android {
    namespace = "app.analo.android"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "app.analo"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-dev"
        buildConfigField("String", "FIREBASE_API_KEY", "\"$firebaseApiKey\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"$firebaseProjectId\"")
    }

    buildTypes {
        debug {
            // Separate application ID and data from future stable builds (DEVELOPMENT.md section 3).
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-debug"
            // Debug-only: point the auth client at a local fake server (emulator host 10.0.2.2) for offline tests.
            buildConfigField("String", "AUTH_BASE_OVERRIDE", "\"$authBaseOverride\"")
            buildConfigField("String", "FIRESTORE_BASE_OVERRIDE", "\"$firestoreBaseOverride\"")
        }
        release {
            buildConfigField("String", "AUTH_BASE_OVERRIDE", "\"\"")
            buildConfigField("String", "FIRESTORE_BASE_OVERRIDE", "\"\"")
            isMinifyEnabled = false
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
    lint { abortOnError = true }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:providers"))
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(kotlin("test"))
}
