plugins { id("com.android.application") }

android {
    namespace = "dev.blackwhite.phone.fixture"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "dev.blackwhite.phone.fixture"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0-test-only"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
