plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseStore: String? = System.getenv("VELTRIX_KEYSTORE_FILE")

android {
    namespace = "id.veltrix.app"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "id.veltrix.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        // CI only: lets the minified release build be smoke-tested on an x86_64 emulator.
        if (project.hasProperty("emulatorAbi")) ndk { abiFilters += "x86_64" }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = file(releaseStore)
            storePassword = System.getenv("VELTRIX_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("VELTRIX_KEY_ALIAS")
            keyPassword = System.getenv("VELTRIX_KEY_PASSWORD")
        }
    }
    buildTypes {
        // Debug builds also run on emulators (instrumented tests).
        debug { ndk { abiFilters += "x86_64" } }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a user keystore the release build is debug-signed: installable for testing only.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Ship only the two languages the app has, and none of the metadata it never reads.
    androidResources { localeFilters += listOf("en", "in") }
    packaging { resources { excludes += listOf("kotlin/**", "kotlin-tooling-metadata.json", "DebugProbesKt.bin", "META-INF/**") } }
    lint { abortOnError = true; checkReleaseBuilds = false; textReport = true }
}

dependencies {
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
}
