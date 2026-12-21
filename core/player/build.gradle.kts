plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "eu.clearsound.core.player"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.media3.exoplayer)
    api(libs.media3.session)
}
