plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "eu.clearsound.core.player"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // The generated tones in all formats the library reads.
    sourceSets { getByName("androidTest").assets.directories.add("../library/src/androidTest/assets") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Test classes share nothing, so two processes halve the wait.
        unitTests.all { it.maxParallelForks = 2 }
    }
}

dependencies {
    api(libs.media3.exoplayer)
    api(libs.media3.session)
    api(libs.coroutines.android)
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.media3.test.utils)
    testImplementation(libs.media3.test.utils.robolectric)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
