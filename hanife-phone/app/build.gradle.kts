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
        versionCode = 2
        versionName = "2.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
dependencies {
    implementation("com.alphacephei:vosk-android:0.3.45")
}
