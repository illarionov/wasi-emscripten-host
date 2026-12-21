/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

val checkout = file("../../vendor/kwasm")
check(checkout.resolve("wasm-core/build.gradle.kts").isFile) {
    "Initialize kwasm with git submodule update --init vendor/kwasm"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
    versionCatalogs {
        create("libs") { from(files(checkout.resolve("gradle/libs.versions.toml"))) }
    }
}

rootProject.name = "kwasm"
include(":annotations", ":core", ":test-support-wat")
project(":annotations").projectDir = checkout.resolve("wasm-annotations")
project(":core").projectDir = checkout.resolve("wasm-core")
project(":test-support-wat").projectDir = checkout.resolve("wasm-wat")
