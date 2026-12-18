// A harmless test fixture for LoanGuard demos. It is not part of LoanGuard.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.yukthi.demoloan"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.yukthi.demoloan"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    // For NotificationCompat.MessagingStyle. Already used by :app.
    implementation(libs.androidx.core.ktx)
}
