/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.sample.chasm.gradle.app

import at.released.weh.bindings.chasm.wasip1.ChasmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.shapes.onError
import io.github.charlietap.chasm.embedding.store

fun main() {
    // Load the WebAssembly binary from the application resources.
    val wasmBinary = checkNotNull(Thread.currentThread().contextClassLoader.getResource("helloworld_wasi.wasm"))
        .readBytes()

    // Create the host and run the code.
    EmbedderHost {
        fileSystem {
            // Make the current directory available to the guest as /data.
            addPreopenedDirectory(".", "/data")
        }
    }.use { embedderHost ->
        val store = store()
        try {
            executeCode(embedderHost, store, wasmBinary)
        } finally {
            // Release the store and its WebAssembly memory, even if execution fails.
            dropStore(store)
        }
    }
}

private fun executeCode(
    embedderHost: EmbedderHost,
    store: Store,
    wasmBinary: ByteArray,
) {
    val module = module(wasmBinary).expect("Cannot decode WebAssembly binary")

    // Prepare only the WASI imports requested by this module.
    val wasiImports = ChasmWasiPreview1Builder(store) {
        host = embedderHost
    }.buildRequired(moduleInfo(module))

    // Instantiate the WebAssembly module with the WASI imports.
    val instance = instance(store, module, wasiImports).expect("Cannot instantiate WebAssembly module")

    // Execute the WASI entry point.
    invoke(store, instance, "_start").onError { failure ->
        // Chasm also reports a normal WASI proc_exit(0) as a host function error.
        check(failure.error == "HostFunctionError(error=0)") { "_start failed: $failure" }
    }
}
