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
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v2.0.3")
}
