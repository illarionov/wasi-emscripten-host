/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import arrow.core.Either
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.error.ReadError
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasi.preview1.memory.read
import at.released.weh.wasi.preview1.memory.write

internal fun createWasiMemoryReader(
    memory: ChasmMemoryAdapter,
    fileSystem: FileSystem,
): ChasmWasiMemoryReader {
    val copyingReader = DefaultWasiMemoryReader(memory, fileSystem)
    val fallback = DirectWasiMemoryReader { fd, strategy, vectors ->
        memory.checkRanges(vectors)
        copyingReader.read(fd, strategy, vectors)
    }
    val delegate = if (memory is CallerMemory) {
        createDirectReader(memory, fileSystem, fallback)
    } else {
        fallback
    }
    return ChasmWasiMemoryReader(memory, fileSystem, delegate)
}

internal class ChasmWasiMemoryReader(
    private val memory: ChasmMemoryAdapter,
    val fileSystem: FileSystem,
    private val delegate: WasiMemoryReader,
) : DirectWasiMemoryReader {
    override fun read(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        vectors: WasiIoVectors,
    ): Either<ReadError, ULong> = delegate.read(fd, strategy, vectors)
}

internal fun createWasiMemoryWriter(
    memory: ChasmMemoryAdapter,
    fileSystem: FileSystem,
): ChasmWasiMemoryWriter {
    val copyingWriter = DefaultWasiMemoryWriter(memory, fileSystem)
    val fallback = DirectWasiMemoryWriter { fd, strategy, vectors ->
        memory.checkRanges(vectors)
        copyingWriter.write(fd, strategy, vectors)
    }
    val delegate = if (memory is CallerMemory) {
        createDirectWriter(memory, fileSystem, fallback)
    } else {
        fallback
    }
    return ChasmWasiMemoryWriter(memory, fileSystem, delegate)
}

internal class ChasmWasiMemoryWriter(
    private val memory: ChasmMemoryAdapter,
    val fileSystem: FileSystem,
    private val delegate: WasiMemoryWriter,
) : DirectWasiMemoryWriter {
    override fun write(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        vectors: WasiIoVectors,
    ): Either<WriteError, ULong> = delegate.write(fd, strategy, vectors)
}

private fun ChasmMemoryAdapter.checkRanges(vectors: WasiIoVectors) {
    // Validating all vectors before I/O prevents an invalid later vector from leaving the file position changed.
    for (index in 0 until vectors.size) {
        checkRange(vectors.address(index), vectors.length(index).toLong())
    }
}

internal expect fun createDirectReader(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryReader,
): WasiMemoryReader

internal expect fun createDirectWriter(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryWriter,
): WasiMemoryWriter

internal expect inline fun <T> tryChasmApi(block: () -> T): T?
