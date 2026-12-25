import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

/**
 * Fluidify on the watch.
 *
 * Three things here are not choices but requirements of the Wearable Data Layer,
 * which silently drops traffic between two apps that are not "the same app":
 *
 *  - the application id is the phone's (`dev.pampa.fluidify.e4` for debug/dev);
 *  - the signing key is the phone's, read from the same `keystore.properties`;
 *  - every build type signs exactly like its phone counterpart, so a `dev` watch
 *    talks to a `dev` phone.
 *
 * The version is the phone's too, read from `app/build.gradle.kts` rather than
 * written here: one release tag carries both APKs, and the Pampa Store publisher
 * reads the version from that one file.
 */
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

/** `versionName` / `versionCode` of the phone app, so the two never drift. */
val phoneBuildScript: String = rootProject.file("app/build.gradle.kts").readText()

fun phoneVersionName(): String =
    Regex("""versionName\s*=\s*"([^"]+)"""").find(phoneBuildScript)?.groupValues?.get(1)
        ?: error("wear: cannot read versionName from app/build.gradle.kts")

fun phoneVersionCode(): Int =
    Regex("""versionCode\s*=\s*(\d+)""").find(phoneBuildScript)?.groupValues?.get(1)?.toInt()
        ?: error("wear: cannot read versionCode from app/build.gradle.kts")

android {
    namespace = "dev.pampa.fluidify.wear"
    compileSdk = 37
    compileSdkMinor = 0

    defaultConfig {
        applicationId = "dev.pampa.fluidify"
        manifestPlaceholders["fluidifyAppLabel"] = "@string/app_name"
        // Wear OS 6, the first with Material 3 Expressive across the system and the
        // floor the companion was designed against.
        minSdk = 36
        targetSdk = 36
        versionCode = phoneVersionCode()
        versionName = phoneVersionName()
        // The watch delivers and updates itself (WatchSelfUpdateWorker, the phone's
        // channel). False only in storeE4, where Pampa Store does it (watch contract v1).
        buildConfigField("boolean", "SELF_DELIVERY", "true")

        // The engine's native library for the watches people wear: 64-bit for the
        // Galaxy Watch 7 and newer, 32-bit for watches whose Wear OS still runs 32-bit
        // apps. Unioned with the build types' own lists, like the phone's.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                enableV1Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".e4"
            manifestPlaceholders["fluidifyAppLabel"] = "@string/app_name_engine_test"
            isMinifyEnabled = false
            if (providers.gradleProperty("signDebugWithRelease").orNull == "true") {
                signingConfig = signingConfigs.findByName("release")
                    ?: error("signDebugWithRelease requires the existing release signing configuration")
            }
            // The Wear emulator's architecture too.
            ndk { abiFilters += "x86_64" }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
        }
        // Release without the shrinker, as on the phone: what to install while working.
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".e4"
            manifestPlaceholders["fluidifyAppLabel"] = "@string/app_name_engine_test"
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += "release"
            ndk { abiFilters += "x86_64" }
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
        }
        // The `.e4` watch build Pampa Store's test build installs (watch contract v1.1):
        // shrunk like release to stay under the Store's 100 MiB, signed with the PC's
        // debug key (the only test fingerprint the Store trusts), arm64-v8a and
        // armeabi-v7a only. Built on the PC: `:wear:assembleStoreE4`.
        create("storeE4") {
            initWith(getByName("release"))
            applicationIdSuffix = ".e4"
            manifestPlaceholders["fluidifyAppLabel"] = "@string/app_name_engine_test"
            matchingFallbacks += "release"
            signingConfig = signingConfigs.getByName("debug")
            // No delivery of its own: the Store installs and updates it. The manifest in
            // src/storeE4 drops REQUEST_INSTALL_PACKAGES and the install components.
            buildConfigField("boolean", "SELF_DELIVERY", "false")
        }
    }

    packaging {
        // Already stripped by Cargo's release profile; re-stripping breaks it, as on the phone.
        jniLibs.keepDebugSymbols += "**/libsquarecore.so"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // What a 2.0.1 and a 2.1.0-beta.7 really write and read, for the tests of an update half done.
    sourceSets["test"].java.srcDir(rootProject.file("tests/versioni-vecchie"))

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                // Real HWUI under Robolectric, so RenderEffect and the AGSL lens draw in the
                // screenshots instead of being skipped.
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                it.maxHeapSize = "3g"
                // Robolectric's Android 16 sandbox reaches into FileDescriptor internals that a
                // modern JDK keeps closed unless asked.
                it.jvmArgs(
                    "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                )
                // The renders need Compose's test activity, which only the debug manifest
                // carries; the other variants run the plain tests.
                if (!it.name.contains("Debug")) it.exclude("**/screenshots/**")
            }
        }
    }
}

dependencies {
    // As in :app: DataStore 1.1.1, the engine's, can crash the very first launch. Nothing brings it
    // to the watch today, and a constraint does not either: it holds if something ever does.
    constraints {
        for (module in listOf("datastore", "datastore-core", "datastore-core-okio", "datastore-preferences", "datastore-preferences-core")) {
            implementation("androidx.datastore:$module:${libs.versions.datastore.get()}")
        }
    }

    implementation(project(":wear-protocol"))
    // The phone's engine and player, for playing on the watch itself.
    implementation(project(":core"))
    implementation(libs.media3.session)
    implementation(project(":engine-wear"))
    // The same installer the phone updates itself with: download, checks, PackageInstaller.
    implementation(project(":engine-update"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.play.services.wearable)
    implementation(libs.androidx.work.runtime)
    implementation(libs.wear.input)
    implementation(libs.wear.compose.navigation)
    implementation(libs.coil.compose)
    implementation(libs.phosphor)
    // The accent of the cover playing, as the phone takes it.
    implementation(libs.androidx.palette)
    // Installs the baseline profiles the Compose libraries ship, which a sideloaded app
    // otherwise never gets: the first swipes after an install are the janky ones without it.
    implementation(libs.androidx.profileinstaller)

    // The system's own surfaces: the tile, the complication, the icon on the watch face.
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.wear.protolayout.material3)
    implementation(libs.wear.complications.data.source)
    implementation(libs.wear.ongoing)
    implementation(libs.wear.phone.interactions)
    implementation(libs.kotlinx.coroutines.guava)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.wear.tiles.renderer)
    debugImplementation(libs.compose.ui.test.manifest)
    // The tile renders draw with Wear's own renderer, whose styles only reach Robolectric
    // through a variant's resources; debug carries them, as it carries the test activity.
    debugImplementation(libs.wear.tiles.renderer)
}

roborazzi {
    // Committed, so the renders can be looked at without building anything.
    outputDir.set(file("screenshots"))
}
