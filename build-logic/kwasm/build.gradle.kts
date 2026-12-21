/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

import org.jetbrains.kotlin.gradle.tasks.KotlinCompileCommon

plugins {
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
}

allprojects {
    group = "io.heapy.kwasm"
    version = "0.1.0-SNAPSHOT"
}

// kwasm 9d5a622 catches OutOfMemoryError in common code. The common metadata
// compiler needs a declaration. JVM and Native already supply their own type.
project(":core") {
    tasks.withType<KotlinCompileCommon>().configureEach {
        if (name == "compileCommonMainKotlinMetadata") {
            source(rootProject.file("metadata/OutOfMemoryError.kt"))
        }
    }
}
