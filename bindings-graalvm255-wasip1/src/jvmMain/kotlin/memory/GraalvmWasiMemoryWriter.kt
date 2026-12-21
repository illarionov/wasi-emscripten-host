/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import arrow.core.Either
import arrow.core.flatMap
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.fdresource.nio.nioWrite
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import at.released.weh.filesystem.nio.op.RunWithChannelFd
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.memory.write
import org.graalvm.wasm.memory.WasmMemory
import java.nio.ByteBuffer

internal class GraalvmWasiMemoryWriter(
    private val memory: GraalvmWasmHostMemoryAdapter,
    private val fileSystem: FileSystem,
) : DirectWasiMemoryWriter {
    private val fallback = DefaultWasiMemoryWriter(memory, fileSystem)
    private val supportsChannels = fileSystem.isOperationSupported(RunWithChannelFd)

    override fun write(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        vectors: WasiIoVectors,
    ): Either<WriteError, ULong> {
        val wasmMemory = memory.wasmMemory

        // A fresh view lets NIO write from guest memory without copying through a temporary stream.
        // Native memory may have no ByteBuffer view. Non-file descriptors also use the fallback.
        val buffer = if (supportsChannels) memoryLibrary.asByteBuffer(wasmMemory) else null
        if (buffer == null) {
            return copy(fd, strategy, vectors)
        }

        val operation = RunWithChannelFd(
            fd = fd,
            block = { result ->
                result.flatMap { channel ->
                    if (vectors.size == 1) {
                        channel.nioWrite(wasmMemory.view(buffer, vectors, 0), strategy)
                    } else {
                        val buffers = Array(vectors.size) { index -> wasmMemory.view(buffer, vectors, index) }
                        channel.nioWrite(buffers, strategy)
                    }
                }
            },
            nonNioResourceFallback = { copy(fd, strategy, vectors) },
        )
        return fileSystem.execute(RunWithChannelFd.key(), operation).mapLeft { it as WriteError }
    }

    private fun copy(
        fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        vectors: WasiIoVectors,
    ): Either<WriteError, ULong> {
        for (index in 0 until vectors.size) {
            memory.wasmMemory.checkRange(vectors.address(index), vectors.length(index).toLong())
        }
        return fallback.write(fd, strategy, vectors)
    }
}

private fun WasmMemory.view(buffer: ByteBuffer, vectors: WasiIoVectors, index: Int): ByteBuffer {
    val address = vectors.address(index)
    val length = vectors.length(index)
    checkRange(address, length.toLong())
    return buffer.slice(address, length)
}
