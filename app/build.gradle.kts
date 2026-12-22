plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.blackwhite.phone"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "dev.blackwhite.phone"
        minSdk = 29
        targetSdk = 36
        versionCode = 16
        versionName = "1.0.13"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val signingStore = providers.environmentVariable("BWP_SIGNING_STORE_FILE").orNull
    if (signingStore != null) {
        signingConfigs {
            create("publisher") {
                storeFile = file(signingStore)
                storePassword = providers.environmentVariable("BWP_SIGNING_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("BWP_SIGNING_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("BWP_SIGNING_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            ndk { debugSymbolLevel = "FULL" }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signingStore != null) signingConfig = signingConfigs.getByName("publisher")
        }
        create("benchmark") {
            initWith(getByName("release"))
            proguardFiles("benchmark-proguard-rules.pro")
            applicationIdSuffix = ".benchmark"
            versionNameSuffix = "-benchmark"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            matchingFallbacks += listOf("release")
        }
    }

    testBuildType = providers.gradleProperty("bwp.testBuildType").getOrElse("debug")

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.compose.ui:ui-android:1.9.3")
    implementation("androidx.compose.foundation:foundation-android:1.9.3")
    implementation("androidx.compose.animation:animation-android:1.9.3")
    // Optional tips and native reviews are handled by Google Play.
    implementation("com.android.billingclient:billing:9.2.1")
    implementation("com.google.android.play:review:2.0.2")
    implementation("com.google.android.play:review-ktx:2.0.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20180813")

    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestCompileOnly("com.google.errorprone:error_prone_annotations:2.23.0")
}
