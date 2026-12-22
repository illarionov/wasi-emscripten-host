/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.multiplatform.test

import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileTree
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.bundling.Zip
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

/**
 * Zips the wasi-testsuite fixtures and adds the archive to the assets of the instrumented Android tests.
 */
fun Project.setupAndroidWasiFixtures(
    files: FileTree,
    archiveFileName: String = "wasi-testsuite.zip",
) {
    val androidWasiFixtures = tasks.register<PackageAndroidWasiFixtures>("packageAndroidWasiFixtures") {
        from(files)
        this.archiveFileName.set(archiveFileName)
    }
    extensions.configure<KotlinMultiplatformAndroidComponentsExtension> {
        onVariants { variant ->
            val deviceTest = checkNotNull(variant.androidTest)
            deviceTest.sources.assets?.addGeneratedSourceDirectory(
                androidWasiFixtures,
                PackageAndroidWasiFixtures::assetsDirectory,
            )
        }
    }
}

abstract class PackageAndroidWasiFixtures : Zip() {
    @get:OutputDirectory
    abstract val assetsDirectory: DirectoryProperty

    init {
        destinationDirectory.set(assetsDirectory)
    }
}
