/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.sample.chasm.gradle.app

import at.released.weh.bindings.chasm.ChasmEmscriptenHostBuilder
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.runtime.value.NumberValue.I32

fun main() {
    // Create the host and run the code.
    EmbedderHost {
        fileSystem {
            // This example gives the guest unrestricted access to the host file system.
            unrestricted = true
        }
    }.use { embedderHost ->
        val store = store()
        try {
            executeCode(embedderHost, store)
        } finally {
            // Release the store and its WebAssembly memory, even if execution fails.
            dropStore(store)
        }
    }
}

private fun executeCode(embedderHost: EmbedderHost, store: Store) {
    // Load and decode the WebAssembly binary from the application resources.
    val wasmBinary = checkNotNull(Thread.currentThread().contextClassLoader.getResource("helloworld.wasm"))
        .readBytes()
    val module = module(wasmBinary).expect("Cannot decode WebAssembly binary")
    val info = moduleInfo(module)

    // Prepare only the WASI and Emscripten imports requested by this module.
    val builder = ChasmEmscriptenHostBuilder(store) {
        host = embedderHost
    }
    val wasiImports = builder.setupWasiPreview1HostFunctions(info)
    val installer = builder.setupEmscriptenFunctions(info)
    val hostImports = installer.emscriptenFunctions + wasiImports

    // Instantiate the WebAssembly module with both sets of imports.
    val instance = instance(store, module, hostImports).expect("Cannot instantiate WebAssembly module")

    // Finalize the Emscripten setup once the module's exports are available.
    val emscriptenRuntime = installer.finalize(instance)

    // Initialize the Emscripten runtime on the main thread.
    emscriptenRuntime.initMainThread()

    // Execute the program's main(argc, argv) function without command-line arguments.
    invoke(
        store = store,
        instance = instance,
        name = "main",
        args = listOf(
            I32(0), // argc is the number of arguments.
            I32(0), // argv is a null pointer because there is no argument array.
        ),
    ).expect("main failed")
}
