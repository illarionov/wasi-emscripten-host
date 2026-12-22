/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.multiplatform

import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    id("at.released.weh.gradle.multiplatform.kotlin")
    id("com.android.kotlin.multiplatform.library")
}

val libs = the<VersionCatalogsExtension>().named("libs")

kotlin {
    android {
        compileSdk {
            val androidCompileSdk = libs.findVersion("androidCompileSdk").get().requiredVersion
            version = release(androidCompileSdk.substringBefore(".").toInt()) {
                minorApiLevel = androidCompileSdk.substringAfter(".", "0").toInt()
            }
        }
        minSdk = libs.findVersion("androidMinSdk").get().requiredVersion.toInt()
        aarMetadata.minCompileSdk = 1
    }
}
