/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.lint

import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

/*
 * Convention plugin that configures Kotlin's built-in ABI validation
 */
@OptIn(ExperimentalAbiValidation::class)
kotlin {
    abiValidation {
        filters.exclude.annotatedWith.add("at.released.weh.common.api.InternalWasiEmscriptenHostApi")
    }
}
