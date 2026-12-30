package eu.clearsound.app.info

import eu.clearsound.app.R

private val Mpl11 = InfoLicense("Mozilla Public License 1.1", R.raw.mpl_1_1)
private val Boost = InfoLicense("Boost Software License 1.0", R.raw.bsl_1_0)

/** What the shared info page (InfoScreen.kt) shows about this app. */
val ThisApp = InfoApp(
    name = "clearsound",
    icon = R.drawable.ic_launcher_foreground,
    // Every language of the app; the website has to be online in them before a release.
    websiteLanguages = setOf("en", "de", "es", "fr", "hi", "id", "it", "nl", "pl", "pt-br", "ru", "sl", "tr", "uk", "ar", "zh-hans", "zh-hant"),
    // From `gradlew :apps:clearsound:dependencies --configuration releaseRuntimeClasspath`. TagLib and UTF8-CPP are
    // inside the TagLib wrapper's native code. TagLib's license asks to say where its source is.
    libraries = listOf(
        InfoLibrary("TagLib (github.com/taglib/taglib)", Mpl11),
        InfoLibrary("TagLib for Android (github.com/Kyant0/taglib)", Apache2),
        InfoLibrary("UTF8-CPP (github.com/nemtrif/utfcpp)", Boost),
        InfoLibrary("Jetpack Compose, Material 3, Material Icons", Apache2),
        InfoLibrary("AndroidX (Activity, Core, DataStore, Lifecycle, Media, Navigation, Room, SQLite, Window, WorkManager)", Apache2),
        InfoLibrary("AndroidX Media3", Apache2),
        InfoLibrary("Accompanist", Apache2),
        InfoLibrary("Coil", Apache2),
        InfoLibrary("Guava", Apache2),
        InfoLibrary("JSpecify", Apache2),
        InfoLibrary("JetBrains annotations, Compose Multiplatform", Apache2),
        InfoLibrary("Kotlin Standard Library, Coroutines, Serialization, AtomicFU", Apache2),
        InfoLibrary("Okio", Apache2),
        InfoLibrary("Protocol Buffers (AndroidX DataStore)", Protobuf),
    ),
)
