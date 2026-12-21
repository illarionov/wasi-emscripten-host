/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.memory

import at.released.weh.filesystem.FileSystem
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasm.core.memory.Memory

internal fun chicoryWasiMemoryReaderProvider(
    fileSystem: FileSystem,
): (Memory) -> WasiMemoryReader = ChicoryLazyMemoryInstance(fileSystem) { memory, fs ->
    if (memory is ChicoryMemoryAdapter) {
        ChicoryWasiMemoryOperations(memory.wasmMemory, fs)
    } else {
        DefaultWasiMemoryReader(memory, fs)
    }
}

internal fun chicoryWasiMemoryWriterProvider(
    fileSystem: FileSystem,
): (Memory) -> WasiMemoryWriter = ChicoryLazyMemoryInstance(fileSystem) { memory, fs ->
    if (memory is ChicoryMemoryAdapter) {
        ChicoryWasiMemoryOperations(memory.wasmMemory, fs)
    } else {
        DefaultWasiMemoryWriter(memory, fs)
    }
}

private class ChicoryLazyMemoryInstance<R : Any>(
    private val fileSystem: FileSystem,
    private val instanceFactory: (memory: Memory, fileSystem: FileSystem) -> R,
) : (Memory) -> R {
    @Volatile
    private var cached: Pair<Memory, R>? = null

    override fun invoke(memory: Memory): R {
        val previous = cached
        if (previous != null && previous.first === memory) {
            return previous.second
        }
        val operations = instanceFactory(memory, fileSystem)
        cached = memory to operations
        return operations
    }
}
