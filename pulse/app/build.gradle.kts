plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.pulse.card"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.pulse.card"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0"
        ndk { abiFilters += listOf("arm64-v8a") }   // phones only; keeps the on-device AI runtime small
    }
    buildTypes { release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // The agent sandbox runs proot from the native library directory, the only place an app may execute files from.
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/libproot*.so" } }
    // ReplayTest: ./gradlew :app:testDebugUnitTest -Preplay.csv=/path/to/tommy-alerts.csv
    testOptions { unitTests.all { t -> (project.findProperty("replay.csv") as String?)?.let { t.systemProperty("replay.csv", it) } } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("com.google.mediapipe:tasks-genai:0.10.35")
    // Tommy triage: inbox/actions database + optional Gemini Nano classifier
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta1")
    // Talks to the Tommy watch app
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    testImplementation("junit:junit:4.13.2")
}
