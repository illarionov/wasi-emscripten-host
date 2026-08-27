/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.memory

import arrow.core.Either
import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.filesystem.error.ReadError
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.wasi.preview1.type.Ciovec
import at.released.weh.wasi.preview1.type.Iovec
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.ReadOnlyMemory

/**
 * Indexed access to WASI buffers, including vectors stored in guest memory.
 *
 * Resolve every descriptor and validate its buffer range before starting I/O.
 * On a read, a destination buffer may overlap the descriptor table itself.
 */
@InternalWasiEmscriptenHostApi
public interface WasiIoVectors {
    public val size: Int
    public fun address(index: Int): WasmPtr
    public fun length(index: Int): Int

    @InternalWasiEmscriptenHostApi
    public companion object {
        public operator fun invoke(memory: ReadOnlyMemory, pointer: WasmPtr, count: Int): WasiIoVectors =
            GuestVectors(memory, pointer, count)
    }
}

private class GuestVectors(
    private val memory: ReadOnlyMemory,
    private val pointer: WasmPtr,
    override val size: Int,
) : WasiIoVectors {
    init {
        require(size >= 0) { "Negative WASI vector count" }
        val end = pointer.toUInt().toLong() + size.toLong() * VECTOR_SIZE
        require(end <= WASM32_ADDRESS_SPACE_SIZE) { "WASI vector table exceeds the wasm32 address space" }
    }

    override fun address(index: Int): WasmPtr = memory.readI32(descriptorAddress(index))
    override fun length(index: Int): Int = memory.readI32(descriptorAddress(index) + Int.SIZE_BYTES)

    private fun descriptorAddress(index: Int): WasmPtr = pointer + index * VECTOR_SIZE

    private companion object {
        const val VECTOR_SIZE = 2 * Int.SIZE_BYTES
        const val WASM32_ADDRESS_SPACE_SIZE = 1L shl 32
    }
}

private class ListVectors<T>(
    private val vectors: List<T>,
    private val addressOf: (T) -> WasmPtr,
    private val lengthOf: (T) -> Int,
) : WasiIoVectors {
    override val size: Int get() = vectors.size
    override fun address(index: Int): WasmPtr = addressOf(vectors[index])
    override fun length(index: Int): Int = lengthOf(vectors[index])
}

@InternalWasiEmscriptenHostApi
public fun interface DirectWasiMemoryReader : WasiMemoryReader {
    public fun read(fd: FileDescriptor, strategy: ReadWriteStrategy, vectors: WasiIoVectors): Either<ReadError, ULong>

    override fun read(
        fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        iovecs: List<Iovec>,
    ): Either<ReadError, ULong> = read(fd, strategy, ListVectors(iovecs, Iovec::buf, Iovec::bufLen))
}

@InternalWasiEmscriptenHostApi
public fun interface DirectWasiMemoryWriter : WasiMemoryWriter {
    public fun write(fd: FileDescriptor, strategy: ReadWriteStrategy, vectors: WasiIoVectors): Either<WriteError, ULong>

    override fun write(
        fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        cioVecs: List<Ciovec>,
    ): Either<WriteError, ULong> = write(fd, strategy, ListVectors(cioVecs, Ciovec::buf, Ciovec::bufLen))
}

@InternalWasiEmscriptenHostApi
public fun WasiMemoryReader.read(
    fd: FileDescriptor,
    strategy: ReadWriteStrategy,
    vectors: WasiIoVectors,
): Either<ReadError, ULong> = if (this is DirectWasiMemoryReader) {
    read(fd, strategy, vectors)
} else {
    read(fd, strategy, List(vectors.size) { Iovec(vectors.address(it), vectors.length(it)) })
}

@InternalWasiEmscriptenHostApi
public fun WasiMemoryWriter.write(
    fd: FileDescriptor,
    strategy: ReadWriteStrategy,
    vectors: WasiIoVectors,
): Either<WriteError, ULong> = if (this is DirectWasiMemoryWriter) {
    write(fd, strategy, vectors)
} else {
    write(fd, strategy, List(vectors.size) { Ciovec(vectors.address(it), vectors.length(it)) })
}
