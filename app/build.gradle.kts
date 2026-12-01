plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "pl.beepoo.messagewidget"
    compileSdk = 35

    defaultConfig {
        applicationId = "pl.beepoo.messagewidget"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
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
    // Odczyt kodów QR ze zdjęć (jak w MESHCORE-WIDGET-OBSERVER-x2).
    implementation("com.google.zxing:core:3.5.3")
}
