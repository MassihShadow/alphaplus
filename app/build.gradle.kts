plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.alphaplus.vpn"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.alphaplus.vpn"
        minSdk = 24
        // targetSdk 28 is intentional: Android 10+ blocks exec() of core binaries
        // for apps targeting API 29+, and Alpha+ ships its Xray / sing-box cores
        // as executables bundled inside the APK (jniLibs trick).
        targetSdk = 28
        versionCode = 1
        versionName = "1.0.0"
        vectorDrawables { useSupportLibrary = true }
    }

    // The optional native TUN engine (hev-socks5-tunnel JNI bridge) is compiled
    // by the CI workflow into app/src/main/jniLibs/arm64-v8a/libalphaplus-tun.so.
    // When the file is missing the app falls back to the bundled tun2socks
    // binary and finally to compatible proxy mode.

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = true }

    // Core binaries live in jniLibs as lib*.so; they must be extracted to disk
    // at install time so the app can exec() them.
    packaging {
        jniLibs { useLegacyPackaging = true }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
