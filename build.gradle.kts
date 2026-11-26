// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
buildscript {
    dependencies {
        // AGP 9 compiles Kotlin itself; this pins the Kotlin version it uses.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.10")
    }
}

plugins {
    id("com.android.application") version "9.3.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10" apply false
}

val versionName = providers.gradleProperty("hometint.versionName").get()
val versionCode = providers.gradleProperty("hometint.versionCode").get()
val releaseApk = project(":app").layout.buildDirectory.file("outputs/apk/release/app-release.apk")

// dist/HomeTint-v<version>.apk: the LSPosed module app on its own.
val distApk = tasks.register<Copy>("distApk") {
    group = "distribution"
    dependsOn(":app:assembleRelease")
    from(releaseApk) { rename { "HomeTint-v$versionName.apk" } }
    into(layout.projectDirectory.dir("dist"))
}

// dist/HomeTint-v<version>.zip: KernelSU / Magisk / APatch module that installs the app.
tasks.register<Zip>("moduleZip") {
    group = "distribution"
    description = "Builds the root-manager module zip (and the plain APK) into dist/"
    dependsOn(":app:assembleRelease", distApk)
    archiveFileName.set("HomeTint-v$versionName.zip")
    destinationDirectory.set(layout.projectDirectory.dir("dist"))
    from("module") {
        filteringCharset = "UTF-8"
        filesMatching("module.prop") { expand("versionName" to versionName, "versionCode" to versionCode) }
    }
    from(releaseApk) { rename { "HomeTint.apk" } }
    // GPL-3.0 and third-party notices travel with the binary.
    from("LICENSE", "NOTICE")
}
