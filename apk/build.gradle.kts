// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
//
// ":apk": writes icon pack APKs on the phone (binary XML, resources.arsc, zip, APK Signature Scheme v2/v3), in plain
// Kotlin with no dependencies and no Android imports, so it is unit-tested here against aapt2 and apksigner.
import java.util.Properties

plugins {
    kotlin("jvm")
}

// Java 17 bytecode (the app's level), built with whichever JDK runs Gradle.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(libs.junit)
}

// The tests write their sample APKs here and check them with the SDK's aapt2/apksigner when those exist.
val sdkDir: String? = rootProject.file("local.properties").takeIf { it.isFile }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }.getProperty("sdk.dir")
} ?: System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")

tasks.test {
    systemProperty("apk.testOut", layout.buildDirectory.dir("test-out").get().asFile.path)
    // The real pack template (the iconpack module's release build), only read; its test is skipped without it.
    systemProperty("iconpack.template", rootProject.file("iconpack/build/outputs/apk/release/iconpack-release-unsigned.apk").path)
    if (sdkDir != null) systemProperty("android.sdk", sdkDir)
    // (When both run, the template first: CI builds it with distApk.)
    mustRunAfter(":iconpack:assembleRelease")
}
