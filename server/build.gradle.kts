// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
//
// ":server": the HomeTint community server (docs/COMMUNITY.md). Plain Kotlin on the JDK's own HTTP server, no other
// libraries; it checks uploads with the same ":format" code the app imports with. `gradlew :server:serverJar` builds
// one runnable jar (server/build/libs/hometint-community.jar).
plugins {
    kotlin("jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

application {
    mainClass.set("moe.shiomi.hometint.server.MainKt")
}

dependencies {
    implementation(project(":format"))
    testImplementation("junit:junit:4.13.2")
}

// The privacy policy (docs/PRIVACY*.md), served at /privacy: bundled as resources, so the page always matches the docs.
tasks.named<ProcessResources>("processResources") {
    from(rootProject.file("docs")) {
        include("PRIVACY.md", "PRIVACY.zh-Hans.md", "PRIVACY.zh-Hant.md", "PRIVACY.ja.md", "RULES.md", "RULES.zh-Hans.md", "RULES.zh-Hant.md", "RULES.ja.md")
        into("privacy")
    }
}

// One jar with everything it needs (the Kotlin standard library and ":format").
val serverJar = tasks.register<Jar>("serverJar") {
    group = "distribution"
    archiveFileName.set("hometint-community.jar")
    manifest { attributes["Main-Class"] = "moe.shiomi.hometint.server.MainKt" }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().filter { it.name.endsWith(".jar") }.map { zipTree(it) } }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**", "META-INF/*.kotlin_module")
    }
}
