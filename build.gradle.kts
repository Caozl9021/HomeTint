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

// The release, one APK per edition: dist/HomeTint-v<version>.apk is the LSPosed edition (a plain LSPosed module: the app
// is all of it), dist/HomeTint-v<version>-noroot.apk the no-root edition.
val distApk = tasks.register<Copy>("distApk") {
    group = "distribution"
    dependsOn(":app:assembleLsposedRelease", ":app:assembleNorootRelease")
    val apks = project(":app").layout.buildDirectory.dir("outputs/apk")
    from(apks.map { it.file("lsposed/release/app-lsposed-release.apk") }) { rename { "HomeTint-v$versionName.apk" } }
    from(apks.map { it.file("noroot/release/app-noroot-release.apk") }) { rename { "HomeTint-v$versionName-noroot.apk" } }
    into(layout.projectDirectory.dir("dist"))
}

// A failed test says why in full (message and stack), also on CI where there is no report to open.
subprojects {
    tasks.withType<Test>().configureEach {
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}
