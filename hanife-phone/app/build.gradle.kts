plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.hanifeteyze.telefon"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.hanifeteyze.telefon"
        minSdk = 23
        targetSdk = 32
        versionCode = 7
        versionName = "3.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
