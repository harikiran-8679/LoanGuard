plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.yukthi.loanguard"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.yukthi.loanguard"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // Hackathon build: signed with the local Android debug keystore (no release keystore is created or
            // committed). Phones that install it see a debug-signed app.
            signingConfig = signingConfigs.getByName("debug")
            // Release only: the two ARM ABIs real phones use. Debug keeps all four so the x86_64 emulator works.
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            // Template setting kept: R8 optimizes only library packages. Whole-app minify + resource shrinking was
            // tried on Day 7 (saves 663,866 bytes) and not kept: see NOTES.md, M2.
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    // JVM tests run with a 512 MB heap cap. The synthetic scalability benchmark runs only with -Plg.bench=true.
    testOptions {
        unitTests.all {
            it.maxHeapSize = "512m"
            it.systemProperty("lg.bench", providers.gradleProperty("lg.bench").orElse("false").get())
        }
    }
    // Every user-facing string must exist in English, Hindi and Telugu.
    lint {
        error += "MissingTranslation"
        // The release build is ARM-only on purpose (abiFilters above); x86_64 ChromeOS devices are not a target.
        disable += "ChromeOsAbiSupport"
    }
    // The language is chosen inside the app, so an app bundle must keep every language's resources.
    bundle {
        language {
            enableSplit = false
        }
    }
    // Team-written OCR sample images, used by the on-device OcrSamplesTest only (not in the app).
    sourceSets {
        getByName("androidTest") {
            assets.directories.add("../tools/ocr_samples")
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // Offline OCR with models bundled in the APK (not the play-services variants, which download models).
    implementation(libs.mlkit.text.latin)
    implementation(libs.mlkit.text.devanagari)
    // O1 experiment (branch day7-telugu-ocr only): Tesseract, used by the instrumented experiment test only.
    androidTestImplementation(libs.tesseract4android)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}