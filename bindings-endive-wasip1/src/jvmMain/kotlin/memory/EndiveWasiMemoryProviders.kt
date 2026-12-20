/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.endive.memory

import at.released.weh.filesystem.FileSystem
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasm.core.memory.Memory
import run.endive.runtime.Instance

internal fun endiveWasiMemoryReaderProvider(
    endiveMemoryProvider: EndiveMemoryProvider,
    fileSystem: FileSystem,
): (Instance) -> WasiMemoryReader = EndiveLazyMemoryInstance(endiveMemoryProvider, fileSystem) { memory, fs ->
    if (memory is EndiveMemoryAdapter) {
        EndiveWasiMemoryOperations(memory.wasmMemory, fs)
    } else {
        DefaultWasiMemoryReader(memory, fs)
    }
}

internal fun endiveWasiMemoryWriterProvider(
    endiveMemoryProvider: EndiveMemoryProvider,
    fileSystem: FileSystem,
): (Instance) -> WasiMemoryWriter = EndiveLazyMemoryInstance(endiveMemoryProvider, fileSystem) { memory, fs ->
    if (memory is EndiveMemoryAdapter) {
        EndiveWasiMemoryOperations(memory.wasmMemory, fs)
    } else {
        DefaultWasiMemoryWriter(memory, fs)
    }
}

private class EndiveLazyMemoryInstance<R : Any>(
    private val endiveMemoryProvider: EndiveMemoryProvider,
    private val fileSystem: FileSystem,
    private val instanceFactory: (memory: Memory, fileSystem: FileSystem) -> R,
) : (Instance) -> R {
    private var moduleInstance: Instance? = null
    private var cachedInstance: R? = null

    override fun invoke(instance: Instance): R {
        val cached = this.cachedInstance
        val moduleInstance = this.moduleInstance
        if (cached != null && moduleInstance == instance) {
            return cached
        }
        val memoryAdapter = endiveMemoryProvider.get(instance)
        val reader = instanceFactory(memoryAdapter, fileSystem)
        this.cachedInstance = reader
        this.moduleInstance = instance
        return reader
    }
}
