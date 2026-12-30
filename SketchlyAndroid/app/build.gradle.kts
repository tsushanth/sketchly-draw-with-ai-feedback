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
        versionCode = 21
        versionName = "1.0.17"
        // Check-in questions (feedback/ExitFeedback.kt): the per-app key for the lifecycle server. Blank = nothing is sent.
        // Release: ORG_GRADLE_PROJECT_exitFeedbackKey="$(security find-generic-password -s LIFECYCLE_KEY_SKETCHLY -a app-lifecycle -w)"
        buildConfigField("String", "EXIT_FEEDBACK_KEY", "\"${(project.findProperty("exitFeedbackKey") as String?) ?: ""}\"")

        // Phone test only (never for an upload): -PdailySketchTestSeconds=60 fires the daily sketch notice 60 s after it is armed.
        buildConfigField("int", "DAILY_SKETCH_TEST_SECONDS", "${(project.findProperty("dailySketchTestSeconds") as String?)?.toIntOrNull() ?: 0}")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
}

dependencies {
    // UserSignalKit: the check-in questions (feedback/ExitFeedback.kt)
    implementation(project(":usersignal"))
    // RatingKit: the Play review card (ReviewAsk.kt)
    implementation(project(":ratingkit"))
    // Core
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation(project(":whatsnew"))
    implementation(project(":update"))
    implementation(project(":enjoy"))
    implementation(project(":notices")) // fix notices: "we're fixing a problem you ran into" card (off until the Worker serves notices)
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

    // Image loading
    implementation(libs.coil.compose)

    // Google Play Billing (Premium subscription)
    implementation("com.android.billingclient:billing-ktx:8.0.0")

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

// A release bundle without the exit-feedback key would ship the questions switched off: refuse to build it.
val exitFeedbackKeyForRelease = (project.findProperty("exitFeedbackKey") as String?).orEmpty()
tasks.matching { it.name == "bundleRelease" }.configureEach {
    doFirst {
        if (exitFeedbackKeyForRelease.isBlank()) throw GradleException("exitFeedbackKey is not set (Keychain LIFECYCLE_KEY_SKETCHLY, account app-lifecycle)")
        if (((project.findProperty("dailySketchTestSeconds") as String?)?.toIntOrNull() ?: 0) > 0) throw GradleException("dailySketchTestSeconds is for phone tests only")
    }
}
