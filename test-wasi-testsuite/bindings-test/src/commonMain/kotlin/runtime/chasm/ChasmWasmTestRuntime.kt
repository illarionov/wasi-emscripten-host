/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.bindings.test.runtime.chasm

import at.released.weh.bindings.chasm.wasip1.ChasmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.bindings.test.runner.WasiTestsuiteArguments
import at.released.weh.wasi.bindings.test.runner.WasmTestRuntime
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.shapes.fold
import io.github.charlietap.chasm.embedding.store
import kotlinx.io.files.Path

internal object ChasmWasmTestRuntime : WasmTestRuntime {
    override val hasOwnStdioTests: Boolean = false

    override fun runTest(
        wasmFile: ByteArray,
        host: EmbedderHost,
        arguments: WasiTestsuiteArguments,
        rootDir: Path,
    ): Int {
        val store: Store = store()
        try {
            val instance = setupInstance(store, wasmFile, host)
            return invokeWasiStart(store, instance)
        } finally {
            dropStore(store)
        }
    }

    private fun setupInstance(
        store: Store,
        wasmFile: ByteArray,
        host: EmbedderHost,
    ): Instance {
        val module = module(wasmFile).expect("Cannot decode WebAssembly binary")
        val hostImports = ChasmWasiPreview1Builder(store) {
            this.host = host
        }.buildRequired(moduleInfo(module))
        return instance(store, module, hostImports).expect("Cannot instantiate WebAssembly module")
    }

    class Factory : WasmTestRuntime.Factory {
        override fun invoke(): WasmTestRuntime = ChasmWasmTestRuntime
        override fun close() = Unit
    }
}

private val HOST_FUNCTION_ERROR_PATTERN = """HostFunctionError\(error=(\d+)\)""".toRegex()

internal fun invokeWasiStart(store: Store, instance: Instance): Int =
    invoke(store, instance, "_start").fold(
        onSuccess = { 0 },
        onError = { executionError ->
            HOST_FUNCTION_ERROR_PATTERN.matchEntire(executionError.error)
                ?.groupValues?.get(1)?.toIntOrNull() ?: -1
        },
    )
