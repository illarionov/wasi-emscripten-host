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
    propertiesFileKey = "weh_bindings_kwasm_version",
    envVariableName = "WEH_BINDINGS_KWASM_VERSION",
).get()

kotlin {
    compilerOptions { optIn.add("io.heapy.kwasm.ExperimentalKwasmApi") }
    jvm()
    iosSimulatorArm64()
    iosArm64()
    linuxArm64()
    linuxX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            api(projects.host)
            api(libs.kwasm.core)
            api(projects.bindingsKwasmWasip1)
            api(projects.emscriptenRuntime)
            api(projects.commonApi)
            implementation(projects.commonUtil)
            implementation(libs.kotlinx.io)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.assertk)
            implementation(libs.kwasm.wat)
        }
    }
}
