plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ai.hemton.companion"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.hemton.companion"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2-stage2"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
