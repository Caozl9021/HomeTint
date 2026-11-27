// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "HomeTint"
include(":app")
// The library format and input checks, shared by the app and the community server.
include(":format")
// The community server (docs/COMMUNITY.md); not part of the app.
include(":server")
// Vendored material-color-utilities (Apache-2.0), compiled as its own module; see third_party/.
include(":mcu")
project(":mcu").projectDir = file("third_party/material-color-utilities")
