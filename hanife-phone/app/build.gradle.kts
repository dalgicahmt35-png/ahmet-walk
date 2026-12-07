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
        versionCode = 3
        versionName = "2.1"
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
    // Vosk Android needs JNA's Android AAR so libjnidispatch.so is packaged
    // under the correct ABI (including arm64-v8a).
    implementation("com.alphacephei:vosk-android:0.3.45") {
        exclude(group = "net.java.dev.jna", module = "jna")
    }
    implementation("net.java.dev.jna:jna:5.17.0@aar")
}
