/*
 * Copyright 2024-2026, the wasm-sqlite-open-helper project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

import at.released.weh.gradle.multiplatform.test.setupCopyFilesToIosTestResources
import at.released.weh.gradle.wasi.testsuite.codegen.TestIgnore
import at.released.weh.gradle.wasi.testsuite.codegen.TestIgnore.IgnoreTarget.JVM_ON_WINDOWS
import at.released.weh.gradle.wasi.testsuite.codegen.generator.WasmRuntimeBindings
import org.gradle.api.tasks.testing.AbstractTestTask
import org.jetbrains.kotlin.gradle.plugin.ExecutionTaskHolder
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTargetWithHostTests
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest

plugins {
    id("at.released.weh.gradle.lint.android-lint-noagp")
    id("at.released.weh.gradle.multiplatform.kotlin")
    id("at.released.weh.gradle.multiplatform.test.jvm")
    id("at.released.weh.gradle.wasi.testsuite.codegen.test-generator")
    kotlin("plugin.serialization")
}

group = "at.released.weh"

private val wasiTestSuiteRoot = layout.projectDirectory.dir("../wasi-testsuite/tests")

private val wasiPreview1Files = wasiTestSuiteRoot.asFileTree.matching {
    include("*/testsuite/wasm32-wasip1/**")
}

setupCopyFilesToIosTestResources(wasiPreview1Files)

// A new binary, JSON specification or fixture can change a test without changing its generated Kotlin wrapper.
tasks.withType<AbstractTestTask>().configureEach {
    inputs.files(wasiPreview1Files).withPathSensitivity(PathSensitivity.RELATIVE)
}

wasiTestsuiteTestGen {
    wasiTestsuiteTestsRoot = wasiTestSuiteRoot
    runtimes = setOf(
        WasmRuntimeBindings.CHASM,
        WasmRuntimeBindings.CHASM_AOT,
        WasmRuntimeBindings.KWASM,
        WasmRuntimeBindings.CHICORY,
        WasmRuntimeBindings.CHICORY_BYTEARRAY_MEMORY,
        WasmRuntimeBindings.ENDIVE,
        WasmRuntimeBindings.ENDIVE_BYTEARRAY_MEMORY,
        WasmRuntimeBindings.GRAALVM,
    )
    rustIgnores = listOf(
        // The Windows JVM backend reports different inode numbers for hard links to the same file.
        TestIgnore("path_link", setOf(JVM_ON_WINDOWS)),
    )
}

kotlin {
    jvm()
    iosSimulatorArm64()
    iosArm64()
    macosArm64()
    linuxArm64()
    linuxX64()

    testableTargets.withType<KotlinNativeTargetWithHostTests> {
        testRuns.all {
            @Suppress("UNCHECKED_CAST")
            (this as ExecutionTaskHolder<KotlinNativeTest>).executionTask.configure {
                environment("WASI_TESTSUITE_ROOT", wasiTestSuiteRoot.asFile.absolutePath)
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.io)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.tempfolder)
            implementation(projects.host)
            implementation(projects.hostTestFixtures)
            implementation(projects.testIoBootstrap)
            implementation(projects.testLogger)
            implementation(projects.testFilesystemAssertions)
            implementation(projects.testIgnoreAnnotations)
        }
        jvmMain.dependencies {
            implementation(kotlin("test-junit"))
            implementation(libs.graalvm255.polyglot.wasm)
        }
        commonTest.dependencies {
            implementation(projects.bindingsChasmWasip1)
            implementation(libs.chasm)
            implementation(projects.bindingsKwasmWasip1)
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation(libs.chasm.aot)
            implementation(libs.chasm.runtime.aot)
            implementation(libs.chicory.wasi)
            implementation(projects.bindingsChicoryWasip1)
            implementation(projects.bindingsEndiveWasip1)
            implementation(projects.bindingsGraalvm255Wasip1)
        }
    }
}
