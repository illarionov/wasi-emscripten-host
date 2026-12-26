/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.bindings.test.runtime.endive

import at.released.weh.bindings.endive.exception.ProcExitException
import at.released.weh.bindings.endive.wasip1.EndiveWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.bindings.test.runner.WasiTestsuiteArguments
import at.released.weh.wasi.bindings.test.runner.WasmTestRuntime
import kotlinx.io.files.Path
import run.endive.runtime.ByteArrayMemory
import run.endive.runtime.ImportValues
import run.endive.runtime.Instance
import run.endive.runtime.WasmRuntimeException
import run.endive.wasm.Parser

internal class EndiveWasmTestRuntime(
    private val useByteArrayMemory: Boolean,
) : WasmTestRuntime {
    override val hasOwnStdioTests: Boolean = false

    override fun runTest(
        wasmFile: ByteArray,
        host: EmbedderHost,
        arguments: WasiTestsuiteArguments,
        rootDir: Path,
    ): Int {
        val functions = EndiveWasiPreview1Builder { this.host = host }.build()
        val imports = ImportValues.builder().withFunctions(functions).build()
        val builder = Instance.builder(Parser.parse(wasmFile))
            .withImportValues(imports)
            .withStart(false)
        if (useByteArrayMemory) {
            builder.withMemoryFactory(::ByteArrayMemory)
        }
        val instance = builder.build()

        return try {
            instance.export("_start").apply()
            0
        } catch (exit: ProcExitException) {
            exit.exitCode
        } catch (trap: WasmRuntimeException) {
            (trap.cause as? ProcExitException)?.exitCode ?: throw trap
        }
    }

    class Factory : WasmTestRuntime.Factory {
        override fun invoke(): WasmTestRuntime = EndiveWasmTestRuntime(useByteArrayMemory = false)
        override fun close() = Unit
    }

    class ByteArrayMemoryFactory : WasmTestRuntime.Factory {
        override fun invoke(): WasmTestRuntime = EndiveWasmTestRuntime(useByteArrayMemory = true)
        override fun close() = Unit
    }
}
