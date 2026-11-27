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
val flavors = listOf("online", "offline")

// dist/HomeTint-v<version>-online.apk and -offline.apk: the two releases (same package and data; the online one has the
// community libraries). HomeTint is a plain LSPosed module: the app is all of it.
val distApk = tasks.register<Copy>("distApk") {
    group = "distribution"
    dependsOn(flavors.map { ":app:assemble${it.replaceFirstChar(Char::uppercase)}Release" })
    for (f in flavors) {
        from(project(":app").layout.buildDirectory.file("outputs/apk/$f/release/app-$f-release.apk")) { rename { "HomeTint-v$versionName-$f.apk" } }
    }
    into(layout.projectDirectory.dir("dist"))
}
