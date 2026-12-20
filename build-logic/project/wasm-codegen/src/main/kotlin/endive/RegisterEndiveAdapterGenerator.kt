/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.endive

import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

internal fun Project.registerEndiveAdapterGenerator(target: AdapterRuntime) {
    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        val generator = tasks.register<GenerateEndiveHostFunctionsBuilderTask>(
            "generate${target.prefix}HostFunctionsBuilder",
        ) {
            runtime.set(target)
            outputDirectory.set(layout.buildDirectory.dir("generated/${target.id}"))
        }

        extensions.configure<KotlinMultiplatformExtension> {
            sourceSets.matching { it.name == "jvmMain" }.configureEach {
                kotlin.srcDir(generator.flatMap { it.outputDirectory })
            }
        }
    }
}
