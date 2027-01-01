plugins {
    id("com.android.application")
}

// Watch Face Format: resource only (no code). The data comes from the card providers in :wear (package com.pulse.card).
android {
    namespace = "com.pulse.card.face"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.pulse.card.face"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
}
