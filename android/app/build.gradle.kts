plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.azadmap.app"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.azadmap.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        create("ci") {
            val store = System.getenv("AZAD_KEYSTORE")
            if (store != null) {
                storeFile = file(store)
                storePassword = System.getenv("AZAD_STORE_PASSWORD")
                keyAlias = System.getenv("AZAD_KEY_ALIAS") ?: "azadmap"
                keyPassword = System.getenv("AZAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("AZAD_KEYSTORE") != null) {
                signingConfigs.getByName("ci")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packagingOptions {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf("META-INF/*")
        }
    }
}

dependencies {
    // Built in CI from SagerNet/sing-box v1.15.0-beta.8 via `make lib_android`.
    // MIT licensed: https://github.com/SagerNet/sing-box
    implementation(files("libs/libbox.aar"))
}
