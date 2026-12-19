plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.kreativekoala.sketchly"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kreativekoala.sketchly"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // On-device AI Feedback (llama.cpp + mtmd, see app/src/main/cpp/).
        // arm64-v8a only for the first pass — matches real hardware
        // this was validated on; x86_64 emulator support (like
        // ReadAloudDescribe added) is a reasonable follow-up, not
        // required for this pass.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DCMAKE_BUILD_TYPE=Release"
                )
                cppFlags += "-std=c++17"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Upload key comes from ~/.gradle/gradle.properties; never put the keystore path or passwords in this repo.
    val uploadStoreFile = providers.gradleProperty("ANDROID_UPLOAD_STORE_FILE").orNull
    signingConfigs {
        create("release") {
            if (uploadStoreFile != null) {
                storeFile = file(uploadStoreFile)
                storePassword = providers.gradleProperty("ANDROID_UPLOAD_STORE_PASSWORD").orNull
                keyAlias = providers.gradleProperty("ANDROID_UPLOAD_KEY_ALIAS").orNull
                keyPassword = providers.gradleProperty("ANDROID_UPLOAD_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (uploadStoreFile != null) signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        jvmToolchain(17)
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    // Core
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Compose
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // Room (local persistence: drawings, sessions)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // DataStore (onboarding / premium flags)
    implementation(libs.datastore.preferences)

    // Networking (AI feedback backend — TODO: real endpoint, see NetworkModule)
    implementation(libs.retrofit)
    implementation(libs.retrofit.moshi)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.moshi)
    ksp(libs.moshi.codegen)

    // Image loading
    implementation(libs.coil.compose)

    // WorkManager — runs the on-device AI Feedback GGUF model download
    // as a foreground-promoted background task (see AiModelDownloadWorker.kt),
    // same pattern as ReadAloudDescribe's GgufDownloadWorker.
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // PaywallKit (shared portfolio subscription/paywall UI)
    implementation(project(":paywallkit"))

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
