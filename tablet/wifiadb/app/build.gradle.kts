plugins { id("com.android.application") }
android {
    namespace = "com.avinash.wifiadb"
    compileSdk = 35
    defaultConfig { applicationId = "com.avinash.wifiadb"; minSdk = 26; targetSdk = 29; versionCode = 2; versionName = "1.1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
