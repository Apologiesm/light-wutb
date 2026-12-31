plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.lightwutb.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lightwutb.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "1.1.1"
    }

    // Generates ultra-light per-CPU APKs AND one universal APK for any device
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val keystorePath = System.getenv("LIGHT_WUTB_KEYSTORE_PATH")?.trim().orEmpty()
            val hasKeystore = keystorePath.isNotBlank() && file(keystorePath).exists()
            // Use a persistent release keystore when CI/local env provides one; fall back to
            // debug signing so release APKs remain sideload-ready without secrets.
            signingConfig = if (hasKeystore) {
                signingConfigs.create("release") {
                    storeFile = file(keystorePath)
                    storePassword = System.getenv("LIGHT_WUTB_KEYSTORE_PASSWORD").orEmpty()
                    keyAlias = System.getenv("LIGHT_WUTB_KEY_ALIAS")?.trim().orEmpty()
                    keyPassword = System.getenv("LIGHT_WUTB_KEY_PASSWORD").orEmpty()
                }
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // NewPipeExtractor uses Java 11 collection/stream helpers (List.of, String.isBlank, ...)
        // that need core library desugaring on minSdk 26.
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.webkit:webkit:1.12.1")
    // MediaSessionCompat + MediaStyle notification for background audio controls.
    implementation("androidx.media:media:1.7.1")
    // Stream extraction for the built-in Download action (GPLv3; see README).
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.5")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.0.4")
}
