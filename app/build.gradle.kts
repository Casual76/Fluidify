import java.util.Properties

/** A build that carries Soloist (`-Pfluidify.soloist=true`): its runtime, and Google's code scanner for the Jam. */
val soloistBuild = providers.gradleProperty("fluidify.soloist").orNull == "true"

plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

/**
 * ABIs the debug and dev builds package.
 *
 * arm64 covers every phone made in the last decade. x86_64 is here for one
 * reason: without it no emulator on an ordinary PC can run this app at all, and
 * an app whose whole argument is how it moves cannot be developed without ever
 * seeing it move. The Rust core itself is built in :core (see `coreAbis`
 * there), for these and the watch's.
 *
 * Packaged is not the same as shipped — see [shippedAbis]: the release build
 * type packages only the phone's.
 */
val nativeAbis = listOf("arm64-v8a", "x86_64")

/**
 * ABIs the *release* APK carries.
 *
 * Only arm64: the store's APK has no reason to be several megabytes heavier for
 * an architecture no phone that installs it will ever have. `dev` and `debug`
 * take everything in [nativeAbis], which is what puts the app on an emulator.
 */
val shippedAbis = listOf("arm64-v8a")

/** NDK for AGP (Bungee's CMake build); keep in step with :core's Cargo build. */
val ndkVersionForCargo = "28.2.13676358"

/**
 * The release signing details, when there are any.
 *
 * Kept in `keystore.properties` beside the project and never committed: a
 * keystore in a repository is a keystore anyone can sign as you with. When the
 * file is absent — a fresh clone, or anyone building this who is not its
 * author — the release build falls back to the debug key, which is fine for
 * running it and useless for distributing it.
 */
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

// Said out loud rather than left to be noticed, because the mistake it heads
// off cannot be taken back. Android refuses an update signed with a key other
// than the installed copy's, so a release published with the debug key can only
// ever be replaced by another debug-signed build — everyone who installed it
// from the Pampa Store has to uninstall by hand, losing the login and the saved
// queue. The store cannot catch this either: its publisher only checks that an
// APK is signed, not by whom. See docs/pampa-store-release.md.
if (keystoreProperties.isEmpty()) {
    logger.warn(
        "Fluidify: keystore.properties is missing, so release builds are signed with the " +
            "debug key and must not be published.",
    )
}

android {
    namespace = "dev.lelonio.square"
    compileSdk = 37
    // The SDK repository only publishes API 37 as the minor-versioned
    // "android-37.0"; without the minor AGP looks for a plain "android-37"
    // that no longer exists as a package.
    compileSdkMinor = 0
    ndkVersion = ndkVersionForCargo

    defaultConfig {
        // Fluidify's own identity, so it installs beside the original Square.
        // The namespace above stays dev.lelonio.square on purpose: the JNI
        // symbols in native/src/ffi.rs are bound to the Java package, not to
        // the application id.
        applicationId = "dev.pampa.fluidify"
        manifestPlaceholders["fluidifyAppLabel"] = "@string/app_name"
        // cpal's Android host is AAudio, which the ndk crate gates at API 26.
        minSdk = 26
        targetSdk = 35
        versionCode = 31
        versionName = "2.1.0-beta.7"

        // The shipped set, and only that. AGP takes the **union** of this and
        // whatever a build type adds — clearing the build type's own list does
        // not remove what was named here — so a default of everything is a
        // release that carries everything, whatever the release block says. That
        // is exactly what happened: the store APK came out at 26 MB with an
        // x86_64 library in it that no phone will ever load. The build types
        // that want more say so themselves; see `dev` and `debug` below.
        ndk {
            abiFilters += shippedAbis
        }
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                // Also the old JAR signature, which nothing on a modern phone
                // needs: v2 and v3 are what Android verifies, and they live in
                // the zip's trailer rather than inside it. The Pampa Store's
                // publisher decides whether an APK is signed by looking for
                // META-INF/MANIFEST.MF, so without this the release is refused
                // as unsigned before anyone looks at it.
                enableV1Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".e4"
            manifestPlaceholders["fluidifyAppLabel"] = "@string/app_name_engine_test"
            isMinifyEnabled = false
            // Optional matching signature for the paired debug watch.
            if (providers.gradleProperty("signDebugWithRelease").orNull == "true") {
                signingConfig = signingConfigs.findByName("release")
                    ?: error("signDebugWithRelease requires the existing release signing configuration")
            }
            // The emulator's architecture too; see the note in defaultConfig.
            ndk {
                abiFilters += nativeAbis
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The real key when there is one, the debug key otherwise — see
            // keystoreProperties above. A build signed with the debug key runs
            // and can be measured; it must never be the one handed to anyone,
            // because every machine's debug key is the same well-known one.
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
        }

        /**
         * What to build while working on the app.
         *
         * A profile of a one-line-change build: R8 3m43s of a 4m12s total, then
         * lint-vital at 50s and the Compose mapping at 32s. Compiling the actual
         * Kotlin was ten seconds. Shrinking a build that is going straight onto
         * a test phone buys nothing and costs almost the entire wall clock.
         *
         * Not `debug`, though — a debuggable build turns off the ART optimiser
         * and leaves Compose's own debug instrumentation in, so scrolling and
         * animation measure far worse than they really are, which is the thing
         * this app is mostly being judged on. This is release without the
         * shrinker: same runtime behaviour, none of the wait.
         *
         * Verify on `release` before shipping — R8 is also what would surface a
         * missing keep rule (reflection over the Retrofit and serialization
         * models above all), and that failure only ever appears in a minified
         * build.
         */
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".e4"
            manifestPlaceholders["fluidifyAppLabel"] = "@string/app_name_engine_test"
            isMinifyEnabled = false
            isShrinkResources = false
            // Added to the shipped set rather than replacing it: these are
            // unioned, which is the whole trap. Without this the one build type
            // that exists to be run while working on the app is the one an
            // emulator cannot run.
            ndk {
                abiFilters += nativeAbis
            }
            // The engine modules only declare debug/release; without a fallback
            // Gradle cannot pick a variant of them for this build type.
            matchingFallbacks += "release"
            // P0 (PRESTAZIONI.md): the build that is measured has to be one a
            // profiler can attach to without being debuggable, which is what
            // `<profileable android:shell="true"/>` says. Only here: release
            // keeps its manifest as it is (D7 baseline), and debug is already
            // debuggable, which implies it.
            isProfileable = true
            // The real key when there is one: a build signed with a different
            // key than the copy already on the phone cannot replace it, and
            // uninstalling first would take the login and the saved queue with
            // it every time.
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        // Required by the vendored :innertube module, which reads java.time.
        isCoreLibraryDesugaringEnabled = true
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
        // Off by default since AGP 8; SquareApplication reads BuildConfig.DEBUG.
        buildConfig = true
    }

    // Static shortcut intents carry literal package IDs in their resources.
    sourceSets["debug"].res.srcDir("src/engineTest/res")
    sourceSets["dev"].res.srcDir("src/engineTest/res")
    // The Jam's code scanner (Google Play services, ML Kit) only in the builds that carry
    // Soloist; the others get a stub with no scanner at all (S7 review, point 1).
    sourceSets["main"].java.srcDir(if (soloistBuild) "src/soloistScanner/java" else "src/noSoloistScanner/java")
    // Soloist's test page (a launcher entry of its own), in the test builds only.
    for (testBuild in listOf("debug", "dev")) {
        sourceSets[testBuild].java.srcDir("src/soloistProbe/java")
        sourceSets[testBuild].res.srcDir("src/soloistProbe/res")
        sourceSets[testBuild].manifest.srcFile("src/soloistProbe/AndroidManifest.xml")
    }

    // Bungee and its JNI wrapper. The Rust core is not built here — :core
    // cross-compiles it and its jniLibs reach this APK through the dependency.
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.maxHeapSize = "3g"
            it.jvmArgs("--add-opens=java.base/jdk.internal.access=ALL-UNNAMED", "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED")
            if (!it.name.contains("Debug")) it.exclude("**/screenshots/**")
        }
    }

    packaging {
        // The Rust cdylib is already stripped by the release profile; letting
        // Gradle re-strip it with the wrong tool breaks the arm64 build.
        jniLibs.keepDebugSymbols += "**/libsquarecore.so"
        // Soloist's runtime (-Pfluidify.soloist=true, see soloist/): the patched
        // glibc goes in byte for byte, and every native library is extracted at
        // install into the native library dir, the one place an app targeting
        // API 29+ may run code from (its launcher and glibc's loader).
        if (providers.gradleProperty("fluidify.soloist").orNull == "true") {
            jniLibs.keepDebugSymbols += "**/libsq*.so"
            jniLibs.useLegacyPackaging = true
        }
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// P0.d (PRESTAZIONI.md): the Compose compiler's own report of what it can skip, once, on request:
// -Pfluidify.composeReports=true writes build/compose-reports and build/compose-metrics.
composeCompiler {
    if (providers.gradleProperty("fluidify.composeReports").orNull == "true") {
        reportsDestination = layout.buildDirectory.dir("compose-reports")
        metricsDestination = layout.buildDirectory.dir("compose-metrics")
    }
}

dependencies {
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.core.ktx)
    // Installs baseline-prof.txt on first run, so the code the bar and the
    // player use is compiled before it is needed rather than while it runs.
    implementation(libs.androidx.profileinstaller)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.ui.test.manifest)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.media3.common)
    implementation(libs.media3.session)
    implementation(libs.media3.exoplayer)
    // DASH, for Spotify's own video: its manifest is a set of segment
    // templates, which is what a DASH source is built to walk.
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.ui)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.coil.compose)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.phosphor)

    // The engine: librespot, its bridge and the player, shared with the watch.
    implementation(project(":core"))
    // Soloist (experimental): its runtime is packaged only with -Pfluidify.soloist=true.
    implementation(project(":soloist"))

    // Fluid Engine: design system (porta con sé Compose e engine-foundation)
    // e aggiornamento in-app via Pampa Store.
    implementation(project(":engine-ui"))
    implementation(project(":engine-update"))
    // The manifest's flags for the Lab (experiment.<key>.off / .hidden, F8.92).
    implementation(project(":engine-config"))
    implementation(project(":engine-account-ui"))
    implementation(project(":engine-diagnostics"))
    implementation(project(":engine-feedback"))
    implementation(project(":engine-ai-bridge"))
    // Soloist's Jam (S7): the QR of the invitation (engine-qr, ZXing core), and Google's code
    // scanner to join one, which scans in its own screen: no camera permission (as in Square).
    // The scanner is proprietary and brings ML Kit's start-up provider and telemetry: only in
    // the builds that carry Soloist, never in the others (S7 review, point 1).
    implementation(project(":engine-qr"))
    if (soloistBuild) implementation("com.google.android.gms:play-services-code-scanner:16.1.0")

    // The watch companion: what the two apps say to each other, and the Data Layer that carries it.
    implementation(project(":wear-protocol"))
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    // Installing the watch app from the phone over wireless debugging; see wear/install.
    // Conscrypt for the TLS 1.3 key export that Wear OS's pairing needs.
    implementation(libs.libadb.android) {
        // libadb 3.0.0's old SPAKE2 artifact ships 4 KB-aligned native libraries.
        exclude(group = "com.github.MuntashirAkon.spake2-java", module = "android")
        // Use the same provider as engine-account for the pairing certificate.
        exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
    }
    // Same pairing API, with 16 KB-aligned arm64/x86_64 ELF LOAD segments.
    implementation("com.github.MuntashirAkon.spake2-java:spake2-android:2.2.1")
    implementation(libs.conscrypt.android)
    // The phone makes the key and certificate for Wear pairing with Bouncy Castle.
    implementation(libs.bouncycastle.prov)

    coreLibraryDesugaring(libs.desugaring)
}

/** Pinned so a build is not at the mercy of upstream's next commit. */
val bungeeTag = "v2.4.24"

/**
 * Clones Bungee, the time-stretching library behind the speed and pitch
 * controls.
 *
 * Fetched rather than vendored: Bungee is MPL-2.0, and keeping the licensed
 * sources exactly as upstream published them — pinned to a tag, never edited —
 * keeps the obligation simple. The build only compiles them; the patched copy
 * of librespot under native/vendor is vendored precisely because it *is*
 * modified, and that difference is the reason for treating the two differently.
 */
val fetchBungee by tasks.registering {
    group = "build"
    description = "Clones the Bungee time-stretch library if it is not present"

    // Everything is resolved here rather than inside the action: a task action
    // that touches the build script gets captured with it, which the
    // configuration cache refuses to serialize.
    val target = rootProject.file("native-dsp/bungee")
    val marker = target.resolve("bungee/Bungee.h")
    val tag = bungeeTag
    outputs.dir(target)

    doLast {
        if (marker.exists()) return@doLast
        target.deleteRecursively()
        target.parentFile.mkdirs()

        val process = ProcessBuilder(
            "git", "clone",
            "--depth", "1",
            "--branch", tag,
            "--recurse-submodules", "--shallow-submodules",
            "https://github.com/bungee-audio-stretch/bungee.git",
            target.absolutePath,
        ).inheritIO().start()

        check(process.waitFor() == 0) { "could not clone Bungee $tag into $target" }
    }
}



// CMake reads Bungee's sources at configure time, so the clone has to have
// happened before any of the native build tasks run.
tasks.matching { it.name.startsWith("configureCMake") || it.name.startsWith("buildCMake") }
    .configureEach { dependsOn(fetchBungee) }

// Native libraries are built by :core now. A leftover app/src/main/jniLibs from before the move is
// ignored by git but not by AGP, which merges it, warns about duplicates and may prefer the stale
// copies to the fresh ones: the build fails here instead, saying what to delete.
val checkNoStaleJniLibs by tasks.registering {
    val stale = layout.projectDirectory.dir("src/main/jniLibs")
    inputs.files(fileTree(stale) { include("**/*.so") }).optional()
    doLast {
        val libraries = stale.asFileTree.matching { include("**/*.so") }.files
        if (libraries.isNotEmpty()) {
            throw GradleException(
                "Old native libraries in app/src/main/jniLibs (${libraries.size} files): delete that folder. " +
                    "The engine is built by :core now; these would shadow it.",
            )
        }
    }
}
tasks.named("preBuild") { dependsOn(checkNoStaleJniLibs) }


// Robolectric uses Conscrypt's desktop native library; the ADB pairing dependency
// carries its Android JNI instead. Exclude that duplicate only from JVM tests.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
}

/**
 * The release's merged manifest against a list kept in the repository
 * (S7 review, point 1): a provider, service, receiver, activity or permission
 * that a dependency brings in by itself fails the build until it is looked at
 * and added to the list on purpose. One list for the builds without Soloist
 * (the same as at 6fbc4cdb), one for those with it.
 */
abstract class CheckManifestComponents : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val baseline: RegularFileProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val android = "http://schemas.android.com/apk/res/android"
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val document = factory.newDocumentBuilder().parse(manifest.get().asFile)
        val found = sortedSetOf<String>()
        val applicationAttributes = listOf("allowBackup", "allowTaskReparenting", "dataExtractionRules",
            "fullBackupContent", "usesCleartextTraffic", "networkSecurityConfig", "debuggable", "permission")
        val componentTags = setOf("activity", "activity-alias", "service", "receiver", "provider")
        val componentAttributes = listOf("exported", "allowTaskReparenting", "permission", "readPermission",
            "writePermission", "authorities", "grantUriPermissions")
        val dataAttributes = listOf("scheme", "host", "port", "path", "pathPrefix", "pathPattern",
            "pathSuffix", "pathAdvancedPattern", "mimeType")
        val uriGroupDataAttributes = listOf("path", "pathPrefix", "pathPattern", "pathSuffix",
            "pathAdvancedPattern", "query", "queryPrefix", "queryPattern", "querySuffix",
            "queryAdvancedPattern", "fragment", "fragmentPrefix", "fragmentPattern",
            "fragmentSuffix", "fragmentAdvancedPattern")
        val uriRules = setOf("grant-uri-permission", "path-permission")
        val tags = listOf("application", "activity", "activity-alias", "service", "receiver", "provider",
            "permission", "uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m")
        for (tag in tags) {
            val nodes = document.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as org.w3c.dom.Element
                val name = if (tag == "application") "<application>" else element.getAttributeNS(android, "name")
                val attributes = when {
                    tag == "application" -> applicationAttributes
                    tag == "permission" -> listOf("protectionLevel")
                    tag.startsWith("uses-permission") -> listOf("maxSdkVersion", "usesPermissionFlags")
                    else -> componentAttributes
                }
                val properties = attributes.filter { element.hasAttributeNS(android, it) }
                    .map { property -> "$property=${element.getAttributeNS(android, property)}" }
                found += (listOf(tag, name) + properties).joinToString(" ")
                val isComponent = tag in componentTags
                val isExported = isComponent && element.getAttributeNS(android, "exported") != "false"
                val children = element.childNodes
                for (j in 0 until children.length) {
                    val child = children.item(j) as? org.w3c.dom.Element ?: continue
                    when {
                        tag == "provider" && child.tagName in uriRules -> {
                            val rules = (0 until child.attributes.length).map { child.attributes.item(it) }
                                .filter { it.namespaceURI == android }
                                .map { "${it.localName}=${it.nodeValue}" }
                                .sorted()
                            found += (listOf("provider-rule", name, child.tagName) + rules).joinToString(" ")
                        }
                        isExported && child.tagName == "intent-filter" -> {
                            val parts = mutableListOf<String>()
                            if (child.hasAttributeNS(android, "autoVerify")) {
                                parts += "autoVerify=${child.getAttributeNS(android, "autoVerify")}"
                            }
                            if (child.hasAttributeNS(android, "priority")) {
                                parts += "priority=${child.getAttributeNS(android, "priority")}"
                            }
                            val actions = sortedSetOf<String>()
                            val categories = sortedSetOf<String>()
                            val datas = sortedSetOf<String>()
                            val uriGroups = mutableListOf<String>()
                            val filterChildren = child.childNodes
                            for (k in 0 until filterChildren.length) {
                                val entry = filterChildren.item(k) as? org.w3c.dom.Element ?: continue
                                when (entry.tagName) {
                                    "action" -> entry.getAttributeNS(android, "name")
                                        .takeIf { it.isNotEmpty() }?.let { actions += "action=$it" }
                                    "category" -> entry.getAttributeNS(android, "name")
                                        .takeIf { it.isNotEmpty() }?.let { categories += "category=$it" }
                                    "data" -> {
                                        val attrs = dataAttributes.filter { entry.hasAttributeNS(android, it) }
                                            .map { attr -> "$attr=${entry.getAttributeNS(android, attr)}" }
                                        if (attrs.isNotEmpty()) datas += "data(${attrs.joinToString(",")})"
                                    }
                                    "uri-relative-filter-group" -> {
                                        val allow = entry.getAttributeNS(android, "allow").ifEmpty { "true" }
                                        val groupDatas = sortedSetOf<String>()
                                        val groupChildren = entry.childNodes
                                        for (m in 0 until groupChildren.length) {
                                            val dataEl = groupChildren.item(m) as? org.w3c.dom.Element ?: continue
                                            if (dataEl.tagName != "data") continue
                                            val attrs = uriGroupDataAttributes.filter { dataEl.hasAttributeNS(android, it) }
                                                .map { attr -> "$attr=${dataEl.getAttributeNS(android, attr)}" }
                                            if (attrs.isNotEmpty()) groupDatas += "data(${attrs.joinToString(",")})"
                                        }
                                        val body = (listOf("allow=$allow") + groupDatas).joinToString(",")
                                        uriGroups += "uri-relative-filter-group($body)"
                                    }
                                }
                            }
                            parts += actions
                            parts += categories
                            parts += datas
                            parts += uriGroups
                            found += (listOf("intent-filter", tag, name) + parts).joinToString(" ")
                        }
                        (tag == "application" || isExported) && child.tagName == "meta-data" -> {
                            val metaName = child.getAttributeNS(android, "name")
                            val metaAttrs = listOf("value", "resource")
                                .filter { child.hasAttributeNS(android, it) }
                                .map { attr -> "$attr=${child.getAttributeNS(android, attr)}" }
                            found += (listOf("meta-data", tag, name, metaName) + metaAttrs).joinToString(" ")
                        }
                    }
                }
            }
        }
        report.get().asFile.apply { parentFile.mkdirs() }.writeText(found.joinToString("\n", postfix = "\n"))
        val allowed = baseline.get().asFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        val added = found - allowed
        val removed = allowed - found
        if (added.isNotEmpty() || removed.isNotEmpty()) {
            throw GradleException(
                "Security attributes in the release manifest differ from ${baseline.get().asFile.name}:\n" +
                    added.joinToString("") { "+ $it\n" } + removed.sorted().joinToString("") { "- $it\n" },
            )
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        tasks.register<CheckManifestComponents>("check${name}ManifestComponents") {
            group = "verification"
            description = "Checks the merged $name manifest against app/manifest-baseline"
            manifest.set(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST))
            baseline.set(layout.projectDirectory.file(if (soloistBuild) "manifest-baseline/release-soloist.txt" else "manifest-baseline/release.txt"))
            report.set(layout.buildDirectory.file("manifest-components/${variant.name}.txt"))
        }
    }
}

// Every release APK or bundle, and `check`, go through it.
tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" || it.name == "check" }
    .configureEach { dependsOn("checkReleaseManifestComponents") }

/**
 * S8: a release that carries Soloist's runtime has to say where the source of its glibc and
 * GCC libraries can be had (LICENSES/Square-Soloist.md, soloist/runtime/sources/). The address
 * is a placeholder until Alessio decides (docs/piano-4.0/soloist/S8-DOMANDE.md, question 1):
 * with -Pfluidify.soloist=true, `assembleRelease` and `bundleRelease` stop while
 * SoloistSources.ADDRESS is still the marker. The test builds and `check` are not held up.
 */
val soloistSourcesFile = layout.projectDirectory.file("src/main/java/dev/lelonio/square/ui/settings/SoloistSources.kt").asFile
val checkSoloistSourcesAddress by tasks.registering {
    group = "verification"
    description = "Fails while the address of Soloist's glibc and GCC source is still the placeholder"
    inputs.file(soloistSourcesFile)
    val file = soloistSourcesFile
    doLast {
        if (Regex("""const val ADDRESS\s*=\s*"\[SEGNAPOSTO""").containsMatchIn(file.readText())) {
            throw GradleException(
                "SoloistSources.ADDRESS is still the placeholder: a release with Soloist cannot say where the source of " +
                    "its glibc and GCC libraries is. Decide it (docs/piano-4.0/soloist/S8-DOMANDE.md, question 1) and write it there.",
            )
        }
    }
}
if (soloistBuild) {
    tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }
        .configureEach { dependsOn(checkSoloistSourcesAddress) }
}
