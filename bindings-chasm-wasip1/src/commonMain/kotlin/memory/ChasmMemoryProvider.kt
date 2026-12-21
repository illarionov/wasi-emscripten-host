/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

// Detekt 1.x cannot parse named context parameters.
@file:Suppress("Wrapping", "NoUnusedImports", "UnusedImports", "SpacingAroundColon")

package at.released.weh.bindings.chasm.memory

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.wasm.core.WasmModules.DEFAULT_MEMORY_EXPORT_NAME
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.host.HostModuleInstance
import io.github.charlietap.chasm.host.HostResources
import io.github.charlietap.chasm.host.ModuleIndex.MemoryIndex
import io.github.charlietap.chasm.host.memory
import io.github.charlietap.chasm.runtime.type.ExternalType
import kotlin.concurrent.Volatile

@InternalWasiEmscriptenHostApi
public class ChasmMemoryProvider(
    private val store: Store,
    private val customMemory: (Store.() -> Memory)?,
    moduleInfo: ModuleInfo? = null,
) {
    private val selection = if (customMemory == null) moduleInfo?.selectMemory() else null
    private val memoryIndex = selection?.index ?: 0

    // Imports can be shared by several modules. Keep only the most recent adapter and
    // check the actual memory on every call, including when a custom provider is used.
    @Volatile
    private var lastAdapter: ChasmMemoryAdapter? = null

    context(_: HostModuleInstance, resources: HostResources)
    public fun forCaller(): ChasmMemoryAdapter {
        val cached = lastAdapter
        val adapter = if (customMemory != null) {
            val memory = store.customMemory()
            if (cached is StoreMemory && cached.memory === memory) {
                return cached
            }
            StoreMemory(store, memory)
        } else {
            val memory = resources.memory(memoryIndex)
            if (cached is CallerMemory && cached.memory === memory) {
                return cached
            }
            CallerMemory(memory, memoryIndex)
        }
        lastAdapter = adapter
        return adapter
    }

    // Emscripten also accesses memory outside host calls, e.g. when initializing the stack.
    public fun forInstance(instance: Instance): ChasmMemoryAdapter {
        val memory = customMemory?.invoke(store) ?: exportedMemory(instance)
        return StoreMemory(store, memory)
    }

    private fun exportedMemory(instance: Instance): Memory {
        val name = selection?.name ?: DEFAULT_MEMORY_EXPORT_NAME
        val export = instance.exports.firstOrNull { it.name == name }
        if (export != null) {
            return export.value as? Memory ?: error("The `$name` export must be a memory")
        }
        // Without ModuleInfo the legacy API only supports a single memory.
        if (selection == null) {
            instance.exports.mapNotNull { it.value as? Memory }.singleOrNull()?.let { return it }
        }
        error("Emscripten requires an export of memory $memoryIndex or a memoryProvider")
    }
}

private class SelectedMemory(val index: Int, val name: String?)

private fun ModuleInfo.selectMemory(): SelectedMemory {
    val named = exports.firstOrNull { it.name == DEFAULT_MEMORY_EXPORT_NAME }
    if (named != null) {
        val index = named.index
        check(named.type is ExternalType.Memory && index is MemoryIndex) { "The `memory` export must be a memory" }
        return SelectedMemory(index.index, named.name)
    }
    // Outside a host call Chasm can only access memory by an export name.
    val alias = exports.firstOrNull { it.index == MemoryIndex(0) }
    return SelectedMemory(0, alias?.name)
}
