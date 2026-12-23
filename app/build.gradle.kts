import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Supabase, Firebase and Google config: local.properties wins, else gradle.properties (committed, public values).
// An empty value (SUPABASE_URL=) keeps the app's data on the device.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun localProperty(name: String) =
    "\"" + (localProperties.getProperty(name) ?: providers.gradleProperty(name).orNull ?: "").trim() + "\""

android {
    namespace = "com.uitdrinkapp.app"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.uitdrinkapp.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "com.uitdrinkapp.app.LocalDataRunner"
        buildConfigField("String", "SUPABASE_URL", localProperty("SUPABASE_URL"))
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", localProperty("SUPABASE_PUBLISHABLE_KEY"))
        // Push notifications when the app is closed (FCM); all four empty means no push.
        buildConfigField("String", "FIREBASE_API_KEY", localProperty("FIREBASE_API_KEY"))
        buildConfigField("String", "FIREBASE_APP_ID", localProperty("FIREBASE_APP_ID"))
        buildConfigField("String", "FIREBASE_PROJECT_ID", localProperty("FIREBASE_PROJECT_ID"))
        buildConfigField("String", "FIREBASE_SENDER_ID", localProperty("FIREBASE_SENDER_ID"))
        // Google sign-in: the Web OAuth client ID that Supabase's Google provider also uses; empty means no Google button.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", localProperty("GOOGLE_WEB_CLIENT_ID"))
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.zxing.core)
    implementation(libs.navigation.fragment)
    implementation(libs.recyclerview)
    implementation(libs.viewpager2)
    implementation(libs.glide)
    implementation(libs.okhttp) // WebSocket for Supabase Realtime
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging) // push notifications when the app is closed
    implementation(libs.credentials) // Google sign-in through Credential Manager
    implementation(libs.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}