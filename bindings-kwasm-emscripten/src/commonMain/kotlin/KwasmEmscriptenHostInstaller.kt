/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm

import at.released.weh.bindings.kwasm.memory.KwasmMemoryProvider
import at.released.weh.bindings.kwasm.wasip1.KwasmWasiPreview1Builder
import at.released.weh.emcripten.runtime.EmscriptenHostFunction
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.HostFunction.HostFunctionType
import at.released.weh.wasm.core.WasmModules.ENV_MODULE_NAME
import at.released.weh.wasm.core.WasmValueTypes
import io.heapy.kwasm.Instance
import io.heapy.kwasm.Linker
import io.heapy.kwasm.binary.FuncType
import io.heapy.kwasm.binary.ImportDesc
import io.heapy.kwasm.binary.Module
import io.heapy.kwasm.binary.ValType

/** Installs WEH imports alongside application-defined functions in a caller-owned linker. */
public class KwasmEmscriptenHostInstaller(
    private val host: EmbedderHost,
) {
    private val memory = KwasmMemoryProvider(host.fileSystem)

    /** Register WASI Preview 1 and env imports. Existing definitions take precedence. */
    public fun install(
        linker: Linker,
        module: Module,
    ) {
        KwasmWasiPreview1Builder(host).install(linker, module)
        val functions = KwasmEnvFunctions(host, memory)
        module.imports.forEach { symbol ->
            if (symbol.module != ENV_MODULE_NAME || symbol.desc !is ImportDesc.Function) {
                return@forEach
            }
            if (linker.isDefined(symbol.module, symbol.field)) {
                return@forEach
            }

            val descriptor = EmscriptenHostFunction.byWasmName[symbol.field] ?: return@forEach
            val function = functions.create(descriptor) ?: return@forEach
            linker.defineCallerAwareFunction(symbol.module, symbol.field, descriptor.type.toFuncType(), function)
        }
    }

    /** Bind the exports after instantiation. The caller runs initMainThread before main. */
    public fun finalize(instance: Instance): KwasmEmscriptenRuntime =
        KwasmEmscriptenRuntime(instance) { memory(instance) }
}

private fun HostFunctionType.toFuncType(): FuncType = FuncType(
    paramTypes.map(::valueType),
    returnTypes.map(::valueType),
)

private fun valueType(type: Int): ValType = when (type) {
    WasmValueTypes.I32 -> ValType.I32
    WasmValueTypes.I64 -> ValType.I64
    WasmValueTypes.F64 -> ValType.F64
    else -> error("Unsupported Emscripten type $type")
}
