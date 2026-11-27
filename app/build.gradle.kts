plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "de.oerlive.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.oerlive.tv"
        minSdk = 22          // Fire OS 5 (ältere Sticks) aufwärts
        targetSdk = 35
        // Auf GitHub zählt die Build-Nummer hoch, damit Updates über die alte Installation gehen
        val run = (System.getenv("RUN_NUMBER") ?: "1").toInt()
        versionCode = run
        versionName = "1.$run"
    }

    // Fester Schlüssel (von GitHub Actions aus signing/oerlive.p12.b64 erzeugt),
    // sonst lokal der Debug-Schlüssel
    val keyFile = file(System.getenv("OERLIVE_KEYSTORE") ?: "none")
    signingConfigs {
        create("fest") {
            storeFile = keyFile
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "oerlive"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keyFile.exists()) signingConfigs.getByName("fest")
                            else signingConfigs.getByName("debug")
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
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")
}
