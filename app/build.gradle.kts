import java.util.Base64
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Reads app/google-services.json (which you download; it is NOT in git)
    alias(libs.plugins.google.services)
}

// The push-only service account key (phase 7). The JSON file stays OUT of git;
// its contents are built into the app so one phone can ping the other.
// Default location: fcm-sender.json next to settings.gradle.kts. Another path
// can be set in local.properties as twogether.fcmSenderFile=C:\\path\\to\\key.json
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val fcmSenderFile = rootProject.file(localProps.getProperty("twogether.fcmSenderFile") ?: "fcm-sender.json")
val fcmSenderKey: String =
    if (fcmSenderFile.exists()) Base64.getEncoder().encodeToString(fcmSenderFile.readBytes()) else ""
if (fcmSenderKey.isEmpty()) {
    logger.warn("Twogether: ${fcmSenderFile.path} not found. Instant push is off (15-minute sync still works).")
} else if (fcmSenderFile.readText().contains("firebase-adminsdk")) {
    logger.warn(
        "Twogether: WARNING! ${fcmSenderFile.name} is Firebase's ADMIN key, and it gets built into the APK. " +
            "Replace it with a push-only key: see step 6 of SETUP.md.",
    )
}

// Release signing key (phase 9). keystore.properties and the .jks file stay OUT
// of git. Without them a release build is simply left unsigned.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "app.twogether"
    // Compose 1.13 needs Android API 37.1+ to compile against (37.2 = "37, minor 2").
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.twogether"
        minSdk = 26
        targetSdk = 36
        // For every update you share: versionCode + 1 (phones refuse a lower or equal one).
        versionCode = 5
        versionName = "1.4"

        // Base64 of the service account JSON ("" if missing: push is then off).
        buildConfigField("String", "FCM_SENDER_KEY", "\"$fcmSenderKey\"")
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Not debuggable (Android's default for release): unlike the debug
            // build, nobody can read the app's private files over USB.
            signingConfig = signingConfigs.findByName("release")
            // Code shrinking (R8) stays off on purpose: Firebase, Tink and Google
            // sign-in all use reflection, and a shrinker mistake would only show
            // up on her phone. Costs a few MB of APK size, nothing else.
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
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.androidx.exifinterface)

    implementation(libs.tink.android)
    implementation(libs.androidx.work.runtime)

    testImplementation(libs.junit)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    implementation(libs.kotlinx.coroutines.play.services)
}
