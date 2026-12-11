plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Numero di build: lo fornisce GitHub Actions, così ogni APK ha una versione nuova.
val numeroBuild = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "it.officina.djvirtuale"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.officina.djvirtuale"
        minSdk = 26
        targetSdk = 35
        versionCode = numeroBuild
        versionName = "0.1.$numeroBuild"
    }

    // Firma fissa: permette di installare le nuove versioni sopra la vecchia
    // senza disinstallare l'app (e senza perdere la cartella scelta).
    signingConfigs {
        getByName("debug") {
            storeFile = file("firma-debug.jks")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.google.guava:guava:33.3.1-android")
}
