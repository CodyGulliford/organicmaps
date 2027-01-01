plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun signingValue(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() }

android {
    namespace = "app.organicmaps.custom"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.organicmaps.custom"
        minSdk = 24
        targetSdk = 36
        versionCode = 26123105
        versionName = "2027.01.01-1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        create("upload") {
            val store = signingValue("ORGMAPS_UPLOAD_STORE_FILE")
            val storePass = signingValue("ORGMAPS_UPLOAD_STORE_PASSWORD")
            val alias = signingValue("ORGMAPS_UPLOAD_KEY_ALIAS")
            val keyPass = signingValue("ORGMAPS_UPLOAD_KEY_PASSWORD")
            if (store != null && storePass != null && alias != null && keyPass != null) {
                storeFile = file(store)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("upload")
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
            useLegacyPackaging = false
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("org.maplibre.gl:android-sdk-opengl:13.9.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-projected:1.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.car.app:app-testing:1.7.0")
    testImplementation("androidx.test:core:1.6.1")
}
