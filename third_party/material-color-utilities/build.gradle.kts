// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
//
// The vendored material-color-utilities as a plain Java library of its own (":mcu"): the sources stay exactly as
// regenerated from upstream (see README.md), and upstream's own compile warnings (sections marked with detached doc
// comments, its use of its own deprecated TonePolarity.NEARER in the 2021 spec) stay out of HomeTint's build output.
plugins {
    `java-library`
}

sourceSets {
    main {
        java.setSrcDirs(listOf("src"))
    }
}

dependencies {
    // Only @NonNull / @Nullable are used (compile time); the app brings the library itself.
    compileOnly("androidx.annotation:annotation-jvm:1.11.0") { isTransitive = false }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
    options.isWarnings = false
    // Also the "uses or overrides a deprecated API" summary note, which -nowarn leaves in.
    options.compilerArgs.add("-XDsuppressNotes")
}
