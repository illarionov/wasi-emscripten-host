/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(io.heapy.kwasm.ExperimentalKwasmApi::class)

package at.released.weh.wasi.bindings.test.kwasm.base

import at.released.weh.bindings.kwasm.exception.ProcExitException
import at.released.weh.bindings.kwasm.wasip1.KwasmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.bindings.test.runner.WasiTestsuiteArguments
import at.released.weh.wasi.bindings.test.runner.WasmTestRuntime
import io.heapy.kwasm.Linker
import io.heapy.kwasm.Store
import io.heapy.kwasm.binary.Module
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path

object KwasmWasmTestRuntime : WasmTestRuntime {
    override val hasOwnStdioTests: Boolean = false

    override fun runTest(
        wasmFile: ByteArray,
        host: EmbedderHost,
        arguments: WasiTestsuiteArguments,
        rootDir: Path,
    ): Int = runBlocking {
        val module = Module.decode(wasmFile)
        val linker = Linker()
        KwasmWasiPreview1Builder(host).install(linker, module)
        val store = Store()
        try {
            val instance = linker.instantiate(module, store)
            instance.runStart()
            instance.invoke("_start")
            0
        } catch (exit: ProcExitException) {
            exit.exitCode
        } finally {
            store.cancel()
        }
    }

    class Factory : WasmTestRuntime.Factory {
        override fun invoke(): WasmTestRuntime = KwasmWasmTestRuntime
        override fun close() = Unit
    }
}
