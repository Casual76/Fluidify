// SPDX-License-Identifier: GPL-3.0-or-later
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Spotify's Soloist as this phone's player: the runtime that lets the official
 * Linux arm64 binary run inside the app (Debian's glibc with Square's patches,
 * a launcher and a libpulse of ours), the engine that starts and watches it,
 * and the bridge from its audio to Android. Phone only, arm64 only. See
 * soloist/README.md and docs/piano-4.0/soloist/.
 *
 * The Kotlin code is always built, so the app compiles the same with or
 * without Soloist. The native runtime is packaged only with
 * `-Pfluidify.soloist=true`: without it nothing `libsq*` reaches the APK and
 * [dev.lelonio.square.playback.soloist.SoloistRuntime.isSupported] says no.
 */
val soloistRuntime: Boolean = providers.gradleProperty("fluidify.soloist").orNull == "true"

/** The project's NDK (r28c): the C below is built with the same clang as Square's. */
val ndkVersionForSoloist = "28.2.13676358"

android {
    namespace = "dev.lelonio.square.soloist"
    compileSdk = 37
    compileSdkMinor = 0
    ndkVersion = ndkVersionForSoloist

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("boolean", "SOLOIST_RUNTIME", soloistRuntime.toString())
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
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

    if (soloistRuntime) {
        // The glibc libraries as committed (rebuilt from Debian by
        // runtime/tools/rebuild_glibc.py), and the C built below.
        sourceSets["main"].jniLibs.srcDirs("runtime/glibc", layout.buildDirectory.dir("generated/soloist/jniLibs"))
    }

    packaging {
        // The patched glibc goes in byte for byte: a strip would move what the
        // patches were checked against, and Debian's files are stripped already.
        jniLibs.keepDebugSymbols += "**/libsq*.so"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core")) // The Connect name shared by the phone and watch.
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    // SoloistPlayer is a Media3 SimpleBasePlayer, the session's player while Soloist plays.
    api(libs.media3.common)
    // The daily check of Soloist's build and its renewal, app open or not.
    implementation(libs.androidx.work.runtime)
    // The Soloist key, sealed with the Keystore (engine-vault).
    implementation(project(":engine-vault"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

/**
 * Checks the committed glibc libraries against runtime/glibc/SHA256SUMS before
 * they are packaged: a library changed by hand, or by a merge, stops the build.
 */
val verifySoloistGlibc by tasks.registering {
    group = "verification"
    description = "Checks the SHA-256 of Soloist's glibc runtime"
    val dir = layout.projectDirectory.dir("runtime/glibc")
    val sums = dir.file("SHA256SUMS").asFile
    val libDir = dir.dir("arm64-v8a").asFile
    inputs.file(sums)
    inputs.dir(libDir)
    val stamp = layout.buildDirectory.file("soloist/glibc.verified")
    outputs.file(stamp)
    doLast {
        val expected = sums.readLines().filter { it.isNotBlank() }.associate { line ->
            val (hash, name) = line.trim().split(Regex("\\s+"), limit = 2)
            name.removePrefix("*") to hash.lowercase()
        }
        val present = libDir.listFiles().orEmpty().filter { it.name.endsWith(".so") }.map { it.name }.toSet()
        check(present == expected.keys) { "runtime/glibc: files ${present.sorted()} do not match SHA256SUMS ${expected.keys.sorted()}" }
        expected.forEach { (name, hash) ->
            val digest = MessageDigest.getInstance("SHA-256").digest(libDir.resolve(name).readBytes())
                .joinToString("") { "%02x".format(it) }
            check(digest == hash) { "runtime/glibc/$name: SHA-256 $digest, expected $hash (see runtime/tools/rebuild_glibc.py)" }
        }
        stamp.get().asFile.apply { parentFile.mkdirs() }.writeText(expected.entries.joinToString("\n") { "${it.value}  ${it.key}" })
    }
}

/**
 * Builds the runtime's C with the NDK's clang, as Square's soloist/README.md
 * says: the launcher for Android (bionic), libpulse and the two seccomp
 * helpers for glibc (aarch64-linux-gnu), linked against the patched libc.
 * Done here rather than committed, so what is packaged is always what the
 * sources say.
 */
val compileSoloistRuntime by tasks.registering {
    group = "build"
    description = "Compiles Soloist's launcher, libpulse and seccomp helpers with the NDK"
    dependsOn(verifySoloistGlibc)

    val sources = layout.projectDirectory.dir("runtime/c").asFile
    val libc = layout.projectDirectory.file("runtime/glibc/arm64-v8a/libsqc.so").asFile
    val out = layout.buildDirectory.dir("generated/soloist/jniLibs/arm64-v8a")
    inputs.dir(sources)
    inputs.file(libc)
    outputs.dir(out)

    // Resolved here, not in the action: the configuration cache keeps only
    // plain values (a task action must not capture the script).
    val os = System.getProperty("os.name").lowercase()
    val host = when {
        os.contains("windows") -> "windows-x86_64"
        os.contains("mac") -> "darwin-x86_64"
        else -> "linux-x86_64"
    }
    val ndk = ndkVersionForSoloist
    val clang = File(android.sdkDirectory, "ndk/$ndk/toolchains/llvm/prebuilt/$host/bin")
        .resolve(if (host.startsWith("windows")) "clang.exe" else "clang")

    doLast {
        check(clang.canExecute()) {
            "NDK $ndk clang not found at $clang: install it with sdkmanager --install \"ndk;$ndk\""
        }
        val dir = out.get().asFile.apply { mkdirs() }
        val glibc = listOf("--target=aarch64-linux-gnu", "-fPIC", "-shared", "-nostdlib", "-O2", "-fno-stack-protector", "-fuse-ld=lld")
        val builds = listOf(
            listOf("--target=aarch64-linux-android26", "-O2", "-o", dir.resolve("libsqlaunch.so").path, sources.resolve("launch.c").path),
            glibc + listOf(
                "-fvisibility=hidden", "-Wl,-soname,libpulse.so.0", "-Wl,--no-undefined",
                "-o", dir.resolve("libsqpulse.so").path, sources.resolve("pulse.c").path, libc.path,
            ),
            glibc + listOf("-Wl,-soname,libsqaudit.so", "-o", dir.resolve("libsqaudit.so").path, sources.resolve("audit.c").path),
            glibc + listOf(
                "-fvisibility=hidden", "-Wl,-soname,libsqguard.so",
                "-o", dir.resolve("libsqguard.so").path, sources.resolve("guard.c").path, libc.path,
            ),
        )
        builds.forEach { args ->
            val process = ProcessBuilder(listOf(clang.path) + args).redirectErrorStream(true).start()
            val log = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { "clang failed for ${args.last { it.endsWith(".c") }}:\n$log" }
        }
    }
}

if (soloistRuntime) {
    tasks.named("preBuild") { dependsOn(compileSoloistRuntime) }
}
