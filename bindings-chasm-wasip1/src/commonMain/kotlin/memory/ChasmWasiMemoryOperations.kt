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
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasi.preview1.type.Ciovec
import at.released.weh.wasi.preview1.type.Iovec

internal fun createWasiMemoryReader(
    memory: ChasmMemoryAdapter,
    fileSystem: FileSystem,
): ChasmWasiMemoryReader {
    val fallback = DefaultWasiMemoryReader(memory, fileSystem)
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
) : WasiMemoryReader {
    override fun read(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        iovecs: List<Iovec>,
    ): Either<ReadError, ULong> {
        iovecs.forEach { memory.checkRange(it.buf, it.bufLen.toLong()) }
        return delegate.read(fd, strategy, iovecs)
    }
}

internal fun createWasiMemoryWriter(
    memory: ChasmMemoryAdapter,
    fileSystem: FileSystem,
): ChasmWasiMemoryWriter {
    val fallback = DefaultWasiMemoryWriter(memory, fileSystem)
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
) : WasiMemoryWriter {
    override fun write(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        cioVecs: List<Ciovec>,
    ): Either<WriteError, ULong> {
        cioVecs.forEach { memory.checkRange(it.buf, it.bufLen.toLong()) }
        return delegate.write(fd, strategy, cioVecs)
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
