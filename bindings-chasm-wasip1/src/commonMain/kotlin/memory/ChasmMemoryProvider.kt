/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

// Detekt 1.x cannot parse named context parameters.
@file:Suppress("Wrapping", "NoUnusedImports", "UnusedImports", "SpacingAroundColon")

package at.released.weh.bindings.chasm.memory

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.host.HostModuleInstance
import io.github.charlietap.chasm.host.HostResources
import io.github.charlietap.chasm.host.memory
import kotlin.concurrent.Volatile

@InternalWasiEmscriptenHostApi
public class ChasmMemoryProvider(
    private val store: Store,
    private val customMemory: (Store.() -> Memory)?,
) {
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
            val memory = resources.memory(0)
            if (cached is CallerMemory && cached.memory === memory) {
                return cached
            }
            CallerMemory(memory)
        }
        lastAdapter = adapter
        return adapter
    }

    // Emscripten also accesses memory outside host calls, e.g. when initializing the stack.
    public fun forInstance(instance: Instance): ChasmMemoryAdapter {
        val memory = customMemory?.invoke(store)
            ?: instance.exports.firstOrNull { it.name == "memory" }?.value as? Memory
            ?: instance.exports.firstNotNullOfOrNull { it.value as? Memory }
            ?: error("Emscripten requires an exported memory or a memoryProvider")
        return StoreMemory(store, memory)
    }
}
