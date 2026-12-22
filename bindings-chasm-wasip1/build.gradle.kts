/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

plugins {
    id("at.released.weh.gradle.lint.binary-compatibility-validator")
    id("at.released.weh.gradle.multiplatform.android")
    id("com.android.lint")
    id("at.released.weh.gradle.multiplatform.publish")
    id("at.released.weh.gradle.wasm.codegen.chasm.chasm-adapter-generator")
}

group = "at.released.weh"
version = wehVersions.getSubmoduleVersionProvider(
    propertiesFileKey = "weh_bindings_chasm_wasip1_version",
    envVariableName = "WEH_BINDINGS_CHASM_WASIP1_VERSION",
).get()

kotlin {
    android {
        namespace = "at.released.weh.bindings.chasm.wasip1"
        lint { checkOnly += "NewApi" }
    }
    jvm()
    iosSimulatorArm64()
    iosArm64()
    linuxArm64()
    linuxX64()
    macosArm64()

    applyDefaultHierarchyTemplate()
    sourceSets {
        val byteArrayMain = create("byteArrayMain") {
            dependsOn(commonMain.get())
        }
        nativeMain {
            dependsOn(byteArrayMain)
        }
        androidMain {
            dependsOn(byteArrayMain)
        }

        commonMain.dependencies {
            api(projects.host)
            api(libs.chasm.embedding.runtime)
            api(projects.commonApi)
            implementation(projects.commonUtil)
            implementation(projects.wasmWasiPreview1)
            implementation(libs.kotlinx.io)
        }
        commonTest.dependencies {
            implementation(libs.chasm)
            implementation(projects.hostTestFixtures)
            implementation(kotlin("test"))
            implementation(libs.assertk)
        }
    }
}
