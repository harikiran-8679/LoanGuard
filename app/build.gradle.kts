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
    // Every user-facing string must exist in English, Hindi and Telugu.
    lint {
        error += "MissingTranslation"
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
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // Offline OCR with models bundled in the APK (not the play-services variants, which download models).
    implementation(libs.mlkit.text.latin)
    implementation(libs.mlkit.text.devanagari)
    // Telugu OCR evaluation (Phase 5): Tesseract with the bundled tessdata_fast tel model, no download.
    implementation(libs.tesseract4android)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}