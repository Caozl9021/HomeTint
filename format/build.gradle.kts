// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
//
// ":format": the library format and the checks for everything that comes from outside (zips, info files, JSON), in
// plain Kotlin with no dependencies, so the app and the community server read and refuse exactly the same things.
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
    testImplementation("junit:junit:4.13.2")
    // ZXing reads every QrCode the tests make (tests only: neither the app nor the server ships it).
    testImplementation("com.google.zxing:core:3.5.3")
}

// A folder of real PNGs for PngCompressTest.samples (size and time), when given: -Ppng.samples=<dir>.
tasks.test {
    providers.gradleProperty("png.samples").orNull?.let { systemProperty("png.samples", it) }
    providers.gradleProperty("png.thorough").orNull?.let { systemProperty("png.thorough", it) }
}
