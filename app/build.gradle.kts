plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.virtualpc11"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.virtualpc11"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // Place a compatible Android ARM64 QEMU executable here as
    // app/src/main/jniLibs/arm64-v8a/libqemu-system-x86_64.so.
    // It is intentionally not fabricated or downloaded by this project.
    sourceSets["main"].jniLibs.srcDir("src/main/jniLibs")
}
