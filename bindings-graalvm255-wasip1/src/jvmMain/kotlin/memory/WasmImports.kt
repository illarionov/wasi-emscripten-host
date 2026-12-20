/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import at.released.weh.bindings.graalvm255.GraalvmHostModule
import at.released.weh.bindings.graalvm255.wasip1.WasiFunctionFactory
import at.released.weh.bindings.graalvm255.wasip1.createFunction
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.graalvm.polyglot.proxy.ProxyObject
import org.graalvm.wasm.ImportDescriptor
import org.graalvm.wasm.WasmModule
import org.graalvm.wasm.constants.ImportIdentifier

/** Collects just the imports declared by one guest. GraalWasm retains them after linking. */
internal class WasmImports(
    private val context: Context,
    private val memory: GraalvmWasmHostMemoryAdapter,
    private val modules: Map<String, GraalvmHostModule>,
    host: EmbedderHost,
    private val wasiModuleName: String?,
    private val envModuleName: String?,
    private val createEnvFunction: ((String) -> ProxyExecutable?)?,
) {
    private val wasi by lazy(LazyThreadSafetyMode.NONE) { WasiFunctionFactory(host, memory) }
    private val imports = mutableMapOf<String, MutableMap<String, Any>>()

    fun addMemory(descriptor: ImportDescriptor, value: Value) {
        imports[descriptor.moduleName()] = mutableMapOf(descriptor.memberName() to value)
    }

    fun addMembers(guest: WasmModule) {
        for (symbol in guest.importedSymbols()) {
            val namespace = symbol.moduleName()
            val name = symbol.memberName()
            // An import may be declared more than once. The memory import is already bound.
            if (imports[namespace]?.containsKey(name) == true) {
                continue
            }

            // Built-in functions take precedence. Custom modules can add other names to env or WASI.
            val value = builtInFunction(symbol) ?: modules[namespace]?.resolve(context, name, memory)
            if (value != null) {
                imports.getOrPut(namespace) { mutableMapOf() }[name] = value
            }
        }
    }

    private fun builtInFunction(symbol: ImportDescriptor): ProxyExecutable? {
        if (symbol.identifier() != ImportIdentifier.FUNCTION) {
            return null
        }
        val name = symbol.memberName()
        if (symbol.moduleName() == envModuleName) {
            createEnvFunction?.invoke(name)?.let { return it }
        }
        return if (symbol.moduleName() == wasiModuleName) wasi.createFunction(name) else null
    }

    fun toProxyObject(): ProxyObject = ProxyObject.fromMap(imports.mapValues { ProxyObject.fromMap(it.value) })
}
