/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

plugins {
    id("at.released.weh.gradle.lint.binary-compatibility-validator")
    id("at.released.weh.gradle.lint.android-lint-noagp")
    id("at.released.weh.gradle.multiplatform.kotlin")
    id("at.released.weh.gradle.multiplatform.publish")
}

group = "at.released.weh"
version = wehVersions.getSubmoduleVersionProvider(
    propertiesFileKey = "weh_bindings_graalvm255_version",
    gradleKey = "weh_bindings_graalvm255_emscripten_version",
    envVariableName = "WEH_BINDINGS_GRAALVM255_EMSCRIPTEN_VERSION",
).get()

kotlin {
    jvm()

    sourceSets {
        commonMain.dependencies {
            api(projects.commonApi)
            api(projects.host)
            api(projects.emscriptenRuntime)
            api(projects.bindingsGraalvm255Wasip1)
            implementation(projects.commonUtil)
            implementation(libs.kotlinx.io)
        }
        jvmMain.dependencies {
            api(libs.graalvm255.polyglot.polyglot)
        }
        jvmTest.dependencies {
            implementation(libs.graalvm255.polyglot.wasm)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.assertk)
        }
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
