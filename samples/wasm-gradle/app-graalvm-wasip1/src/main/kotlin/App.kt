/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.sample.graalvm.gradle.app

import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.PolyglotException
import org.graalvm.polyglot.Source

internal object App

const val HELLO_WORLD_MODULE_NAME: String = "helloworld"

fun main() {
    // Create Host and run code
    EmbedderHost {
        fileSystem {
            addPreopenedDirectory(".", "/data")
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Prepare Source
    val source = Source.newBuilder("wasm", App::class.java.getResource("helloworld_wasi.wasm"))
        .name(HELLO_WORLD_MODULE_NAME)
        .build()

    // Set up WASI Preview 1 with this application's host resources.
    val wasi = GraalvmWasiPreview1Builder {
        host = embedderHost
    }

    try {
        // Compile the source, then create an instance with the WASI imports.
        Context.create("wasm").use { context ->
            val module = context.eval(source)
            val instance = wasi.instantiate(context, module)

            // Start the command through its exported entry point.
            instance.getMember("exports").invokeMember("_start")
        }
    } catch (exit: PolyglotException) {
        // A WASI command can finish by calling proc_exit instead of returning.
        if (!exit.isExit || exit.exitStatus != 0) {
            throw exit
        }
    }
}
