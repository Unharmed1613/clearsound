import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Machine-specific settings: SDK path, where the signing key lives.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "eu.clearsound.app"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "eu.clearsound.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // App signing key, shared by the Play bundle and a later website APK; Google Play gets a copy.
        // Key and password are kept outside the repo: appSigning.keystoreProperties in local.properties
        // names the file with storeFile (relative to that file), passwords and alias.
        // Without that entry release builds are left unsigned; if the file is missing, too, but with a warning.
        val releaseProps = localProperties.getProperty("appSigning.keystoreProperties")?.let { file(it) }
        if (releaseProps != null && releaseProps.exists()) {
            val p = Properties()
            releaseProps.inputStream().use { p.load(it) }
            create("release") {
                storeFile = releaseProps.resolveSibling(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        } else if (releaseProps != null) {
            logger.warn(
                "WARNING: release builds are not signed, because the file named by appSigning.keystoreProperties " +
                    "in local.properties does not exist: $releaseProps\n" +
                    "Write the path with / instead of \\, which is lost in a properties file.",
            )
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            // Own package id, so the debug build installs next to a store version.
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        // Release code under its own package id, to try the shrunk app next to the debug and store versions.
        create("trial") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".trial"
            versionNameSuffix = "-trial"
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources { generateLocaleConfig = true }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Test classes share nothing, so two processes halve the wait.
        unitTests.all { it.maxParallelForks = 2 }
    }
}

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:player"))
    implementation(project(":core:library"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.compose.material.icons)
    implementation(libs.coil.compose)
    implementation(libs.datastore.preferences)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
}
