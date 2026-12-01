plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Numer buildu z GitHub Actions (github.run_number) – każde APK ma wyższy versionCode niż poprzednie.
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toInt()

android {
    namespace = "pl.beepoo.messagewidget"
    compileSdk = 35

    defaultConfig {
        applicationId = "pl.beepoo.messagewidget"
        minSdk = 26
        targetSdk = 35
        versionCode = 100 + buildNumber
        versionName = "0.3.$buildNumber"
    }

    // Stały klucz (w repo, jak w MESHCORE-WIDGET-OBSERVER-x2), żeby każde APK z GitHub Actions
    // instalowało się jako aktualizacja poprzedniego.
    signingConfigs {
        create("ci") {
            storeFile = file("msgwidget-ci.p12")
            storeType = "pkcs12"
            storePassword = "msgwidget"
            keyAlias = "msgwidget"
            keyPassword = "msgwidget"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("ci") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("ci")
        }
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
