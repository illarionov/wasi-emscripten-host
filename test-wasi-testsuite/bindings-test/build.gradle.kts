/*
 * Copyright 2024-2026, the wasm-sqlite-open-helper project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

import at.released.weh.gradle.multiplatform.test.setupAndroidWasiFixtures
import at.released.weh.gradle.multiplatform.test.setupCopyFilesToIosTestResources
import at.released.weh.gradle.wasi.testsuite.codegen.TestIgnore
import at.released.weh.gradle.wasi.testsuite.codegen.TestIgnore.IgnoreTarget.JVM_ON_WINDOWS
import at.released.weh.gradle.wasi.testsuite.codegen.TestIgnore.IgnoreTarget.NIO_ON_ANDROID
import at.released.weh.gradle.wasi.testsuite.codegen.generator.WasmRuntimeBindings
import org.jetbrains.kotlin.gradle.plugin.ExecutionTaskHolder
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTargetWithHostTests
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest

plugins {
    id("at.released.weh.gradle.multiplatform.android")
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
setupAndroidWasiFixtures(wasiPreview1Files)

// A new binary, JSON specification or fixture can change a test without changing its generated Kotlin wrapper.
tasks.withType<AbstractTestTask>().configureEach {
    inputs.files(wasiPreview1Files).withPathSensitivity(PathSensitivity.RELATIVE)
}

wasiTestsuiteTestGen {
    wasiTestsuiteTestsRoot = wasiTestSuiteRoot
    androidRuntimes = setOf(
        WasmRuntimeBindings.CHASM,
        WasmRuntimeBindings.KWASM,
        WasmRuntimeBindings.CHICORY,
        WasmRuntimeBindings.ENDIVE,
    )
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
        // Windows JVM reports different inode numbers. Android's app sandbox denies creating hard links.
        TestIgnore("path_link", setOf(NIO_ON_ANDROID, JVM_ON_WINDOWS)),
        // Android NIO can round file timestamps, and these cases compare them for equality.
        TestIgnore("fd_filestat_set", setOf(NIO_ON_ANDROID)),
        TestIgnore("path_filestat", setOf(NIO_ON_ANDROID)),
        TestIgnore("symlink_filestat", setOf(NIO_ON_ANDROID)),
    )
}

kotlin {
    android {
        namespace = "at.released.weh.wasi.bindings.test"
        androidResources.enable = true
        withDeviceTest {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
        packaging {
            resources.excludes.add("THIRD-PARTY.txt")
        }
    }
    jvm()
    iosSimulatorArm64()
    iosArm64()
    macosArm64()
    linuxArm64()
    linuxX64()

    applyDefaultHierarchyTemplate()

    testableTargets.withType<KotlinNativeTargetWithHostTests> {
        testRuns.all {
            @Suppress("UNCHECKED_CAST")
            (this as ExecutionTaskHolder<KotlinNativeTest>).executionTask.configure {
                environment("WASI_TESTSUITE_ROOT", wasiTestSuiteRoot.asFile.absolutePath)
            }
        }
    }

    sourceSets {
        all {
            languageSettings {
                optIn("io.heapy.kwasm.ExperimentalKwasmApi")
            }
        }

        commonMain.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.io)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.tempfolder)
            implementation(libs.chasm)
            implementation(libs.kwasm.core)
            implementation(projects.bindingsChasmWasip1)
            implementation(projects.bindingsKwasmWasip1)
            implementation(projects.host)
            implementation(projects.hostTestFixtures)
            implementation(projects.testIoBootstrap)
            implementation(projects.testLogger)
            implementation(projects.testFilesystemAssertions)
            implementation(projects.testIgnoreAnnotations)
        }
        // Common code for jvmMain and androidMain.
        val commonJvmMain = create("commonJvmMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(kotlin("test-junit"))
                implementation(libs.chicory.wasi)
                implementation(projects.bindingsChicoryWasip1)
                implementation(projects.bindingsEndiveWasip1)
            }
        }

        jvmMain {
            dependsOn(commonJvmMain)
            dependencies {
                implementation(libs.graalvm255.polyglot.wasm)
                implementation(libs.chasm.aot)
                implementation(libs.chasm.runtime.aot)
                implementation(projects.bindingsGraalvm255Wasip1)
            }
        }
        androidMain {
            dependsOn(commonJvmMain)
            dependencies {
                implementation(libs.androidx.test.monitor)
            }
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("androidDeviceTest") {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.androidx.test.runner)
                // The Android temp-folder implementation uses atomicfu at runtime.
                runtimeOnly(libs.atomicfu.runtime)
            }
        }
    }
}
