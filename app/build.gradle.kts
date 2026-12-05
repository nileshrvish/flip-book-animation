plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.flipbookstudio.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.flipbookstudio.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3.0"
    }

    // One APK per CPU type keeps each download smaller. Nearly every modern phone is arm64-v8a.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    signingConfigs {
        // Optional release keystore, read from environment variables (see README).
        create("release") {
            val ks = System.getenv("FLIPBOOK_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("FLIPBOOK_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("FLIPBOOK_KEY_ALIAS")
                keyPassword = System.getenv("FLIPBOOK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val ks = System.getenv("FLIPBOOK_KEYSTORE")
            signingConfig = if (ks != null && file(ks).exists()) {
                signingConfigs.getByName("release")
            } else {
                // Falls back to the debug key so the APK can still be installed directly.
                signingConfigs.getByName("debug")
            }
        }
    }

    androidResources {
        // The model is memory-mapped from assets, so it must be stored uncompressed.
        noCompress += listOf("onnx", "bin", "txt")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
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
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Optional: point Robolectric at pre-downloaded Android jars (ROBOLECTRIC_JARS=/path).
            System.getenv("ROBOLECTRIC_JARS")?.let { dir ->
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", dir)
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.github.csukuangfj.piper-phonemize:piper-phonemize:v1.6.1")
    testImplementation("junit:junit:4.13.2")
    // ONNX Runtime Java API for the on-phone image model (classes only; the native libraries are
    // renamed copies in jniLibs, see scripts/fetch_models.sh)
    implementation(files("libs/onnxruntime-android-classes.jar"))
    testImplementation("org.robolectric:robolectric:4.14.1")
    // desktop build of the same ONNX Runtime, to test the image pipeline on the computer
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.32.0")
}

// The Kokoro model, the sherpa-onnx and ONNX Runtime native libraries are large, so they are not kept in git.
// Run scripts/fetch_models.sh once before building.
val checkModels by tasks.registering {
    doLast {
        val needed = listOf(
            "src/main/assets/kokoro/model.int8.onnx",
            "src/main/assets/kokoro/voices.bin",
            "src/main/assets/kokoro/tokens.txt",
            "src/main/jniLibs/arm64-v8a/libsherpa-onnx-jni.so",
            "src/main/jniLibs/arm64-v8a/libonnxruntime_img.so",
            "libs/onnxruntime-android-classes.jar",
        )
        val missing = needed.filter { !file(it).exists() }
        if (missing.isNotEmpty()) {
            throw GradleException("Missing $missing. Run scripts/fetch_models.sh first.")
        }
    }
}
tasks.named("preBuild") { dependsOn(checkModels) }
