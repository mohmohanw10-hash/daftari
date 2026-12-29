plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.daftari.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.daftari.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 62
        versionName = "5.46.1"
        // light build: native libs for arm64 only; OCR/Vosk models downloaded on first use
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // stable signing key in the repo so updates install over the old version
    signingConfigs {
        getByName("debug") {
            val jks = rootProject.file("keystore/debug.jks")
            val p12 = rootProject.file("keystore/debug.p12")
            val ks = if (jks.exists()) jks else p12.takeIf { it.exists() }
            if (ks != null) {
                storeFile = ks
                storeType = if (ks.name.endsWith(".jks")) "JKS" else "PKCS12"
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=kotlin.RequiresOptIn",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
        )
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/DEPENDENCIES",
            "META-INF/LICENSE", "META-INF/LICENSE.txt",
            "META-INF/NOTICE", "META-INF/NOTICE.txt", "META-INF/INDEX.LIST",
            "META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/*.EC",
            "META-INF/*.SIG", "META-INF/*.SIGN",
            "META-INF/**/*.SF", "META-INF/**/*.DSA", "META-INF/**/*.RSA", "META-INF/**/*.EC",
            "META-INF/versions/**/META-INF/*.SF", "META-INF/versions/**/META-INF/*.RSA",
            "META-INF/versions/**/META-INF/*.DSA", "META-INF/versions/**/META-INF/*.EC"
        )
        resources.pickFirsts += setOf("META-INF/services/*", "META-INF/*.kotlin_module")
        jniLibs.pickFirsts += listOf("**/libc++_shared.so", "**/libomp.so")
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("com.github.adaptech-cz.Tesseract4Android:tesseract4android-openmp:4.8.0")
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
