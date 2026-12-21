/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.wasip1

import at.released.weh.bindings.kwasm.exception.ProcExitException
import at.released.weh.bindings.kwasm.memory.KwasmMemoryProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import io.heapy.kwasm.Linker
import io.heapy.kwasm.Value
import io.heapy.kwasm.binary.FuncType
import io.heapy.kwasm.binary.ImportDesc
import io.heapy.kwasm.binary.Module
import io.heapy.kwasm.binary.ValType

/** Registers the guest's WASI imports. The caller owns the host, linker and store. */
public class KwasmWasiPreview1Builder(
    private val host: EmbedderHost,
) {
    public fun install(
        linker: Linker,
        module: Module,
        moduleName: String = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
    ) {
        val imports = WasiImports(linker, moduleName, host)
        module.imports.forEach { symbol ->
            if (symbol.module != moduleName || symbol.desc !is ImportDesc.Function) {
                return@forEach
            }
            if (linker.isDefined(moduleName, symbol.field)) {
                return@forEach
            }

            if (symbol.field == "proc_exit") {
                val type = FuncType(listOf(ValType.I32), emptyList())
                linker.defineFunction(moduleName, symbol.field, type) { args ->
                    throw ProcExitException((args.single() as Value.I32).v)
                }
            } else {
                imports.register(symbol.field)
            }
        }
    }
}

internal class WasiImports(
    val linker: Linker,
    val moduleName: String,
    val host: EmbedderHost,
) {
    val memory = KwasmMemoryProvider(host.fileSystem)
}
