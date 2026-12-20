/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import at.released.weh.bindings.graalvm255.ext.withWasmContext
import at.released.weh.bindings.graalvm255.wasip1.createWasiFunctions
import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.graalvm.polyglot.proxy.ProxyObject
import org.graalvm.wasm.WasmContext
import org.graalvm.wasm.WasmInstance
import org.graalvm.wasm.WasmModule
import org.graalvm.wasm.api.Executable
import org.graalvm.wasm.constants.Sizes.NO_MEMORY_MAXIMUM
import org.graalvm.wasm.memory.WasmMemory
import org.graalvm.wasm.memory.WasmMemoryFactory

/**
 * GraalWasm accepts host functions through the public Polyglot import object. The Polyglot API
 * does not expose memory declarations or private memories, so we use GraalWasm for those.
 */
@InternalWasiEmscriptenHostApi
public fun instantiateWasmModule(
    context: Context,
    module: Value,
    host: EmbedderHost,
    memory: GraalvmWasmHostMemoryAdapter,
    memorySource: MemorySource?,
    wasiModuleName: String?,
    envModuleName: String? = null,
    envFunctions: Map<String, ProxyExecutable> = emptyMap(),
): Value {
    require(module.context == context && module.canInstantiate()) {
        "Expected a compiled WebAssembly module from this context"
    }
    val imports = mutableMapOf<String, MutableMap<String, Any>>()
    if (wasiModuleName != null) {
        imports[wasiModuleName] = createWasiFunctions(host, memory).toMutableMap()
    }
    if (envModuleName != null) {
        imports.getOrPut(envModuleName) { mutableMapOf() }.putAll(envFunctions)
    }

    context.withWasmContext { wasm ->
        val guest = wasm.environment().asGuestValue(module) as WasmModule
        if (guest.memoryCount() > 0 && guest.memoryIsShared(0)) {
            wasm.memWaitCallback = Executable(WasmMemoryWaitCallback(host.rootLogger)::execute)
            wasm.memNotifyCallback = Executable(WasmMemoryNotifyCallback(host.rootLogger)::execute)
        }
        val descriptor = guest.importedMemory(0)
        if (descriptor != null) {
            val importedMemory = wasm.createImportedMemory(guest, memorySource)
            memory.bind(importedMemory)
            val members = imports.getOrPut(descriptor.moduleName()) { mutableMapOf() }
            members[descriptor.memberName()] = context.asValue(importedMemory)
        } else {
            require(memorySource == null) { "The guest does not import memory" }
        }
    }

    val importObject = ProxyObject.fromMap(imports.mapValues { ProxyObject.fromMap(it.value) })
    val instance = module.newInstance(importObject)
    context.withWasmContext { wasm ->
        val guest = wasm.environment().asGuestValue(instance) as WasmInstance
        if (guest.module().memoryCount() > 0) {
            memory.bind(guest.memory(0))
        }
    }
    return instance
}

private fun WasmContext.createImportedMemory(module: WasmModule, source: MemorySource?): WasmMemory {
    val spec = when (source) {
        null -> null
        is MemorySource.NewMemory -> source.spec
        is MemorySource.ExistingMemory -> {
            return environment().asGuestValue(source.memory) as? WasmMemory
                ?: error("Expected a WebAssembly memory from the same context")
        }
    }

    val maximum = when {
        spec != null -> spec.maxSize.count
        module.memoryHasMaximumSize(0) -> module.memoryMaximumSize(0)
        else -> NO_MEMORY_MAXIMUM
    }
    return WasmMemoryFactory.createMemory(
        spec?.minSize?.count ?: module.memoryInitialSize(0),
        maximum,
        spec?.supportMemory64 ?: module.memoryHasIndexType64(0),
        spec?.sharedMemory ?: module.memoryIsShared(0),
        spec?.useUnsafeMemory ?: contextOptions.useUnsafeMemory(),
        contextOptions.directByteBufferMemoryAccess(),
        this,
    )
}
