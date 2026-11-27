// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
buildscript {
    dependencies {
        // AGP 9 compiles Kotlin itself; this pins the Kotlin version it uses.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

val versionName = providers.gradleProperty("hometint.versionName").get()
val versionCode = providers.gradleProperty("hometint.versionCode").get()
val releaseApk = project(":app").layout.buildDirectory.file("outputs/apk/release/app-release.apk")

// dist/HomeTint-v<version>.apk: the release (HomeTint is a plain LSPosed module: the app is all of it).
val distApk = tasks.register<Copy>("distApk") {
    group = "distribution"
    dependsOn(":app:assembleRelease")
    from(releaseApk) { rename { "HomeTint-v$versionName.apk" } }
    into(layout.projectDirectory.dir("dist"))
}
