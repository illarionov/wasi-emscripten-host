/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.sample.graalvm.gradle.app

import at.released.weh.bindings.graalvm255.GraalvmHostFunctionInstaller
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value

internal object App

const val HELLO_WORLD_MODULE_NAME: String = "helloworld"

fun main() {
    // Create Host and run code
    EmbedderHost {
        fileSystem {
            unrestricted = true
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Prepare Source
    val source = Source.newBuilder("wasm", App::class.java.getResource("helloworld.wasm"))
        .name(HELLO_WORLD_MODULE_NAME)
        .build()

    // Set up the Polyglot context and the host functions for env and WASI.
    Context.create("wasm").use { context ->
        val installer = GraalvmHostFunctionInstaller(context) {
            host = embedderHost
        }

        // Compile the module and link its imports to the host functions.
        val module = context.eval(source)
        installer.instantiate(module).use { environment ->
            // Initialize the Emscripten runtime and run the guest's constructors before main.
            environment.emscriptenRuntime.initMainThread()
            run(environment.instance)
        }
    }
}

private fun run(instance: Value) {
    // This example passes no command-line arguments, so argv is a null pointer.
    val mainFunction = instance.getMember("exports").getMember("main")
    val argc = 0
    val argv = 0
    mainFunction.execute(argc, argv).asInt()
}
