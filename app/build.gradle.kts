plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.adipatria.tradebotrs"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.adipatria.tradebotrs"
        minSdk = 26
        targetSdk = 34
        versionCode = System.getenv("CI_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("CI_VERSION_NAME") ?: "1.0.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        val ksFile = file("release.p12")
        if (ksFile.exists() && !System.getenv("RELEASE_STORE_PASS").isNullOrEmpty()) {
            create("release") {
                storeFile = ksFile
                storeType = "PKCS12"
                storePassword = System.getenv("RELEASE_STORE_PASS")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "tradebotrs"
                keyPassword = System.getenv("RELEASE_KEY_PASS") ?: System.getenv("RELEASE_STORE_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.webkit:webkit:1.11.0")
}
