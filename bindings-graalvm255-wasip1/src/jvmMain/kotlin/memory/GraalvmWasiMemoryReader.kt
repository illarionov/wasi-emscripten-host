/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import arrow.core.Either
import arrow.core.flatMap
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.error.ReadError
import at.released.weh.filesystem.fdresource.nio.nioRead
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import at.released.weh.filesystem.nio.op.RunWithChannelFd
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.type.Iovec

internal class GraalvmWasiMemoryReader(
    private val memory: GraalvmWasmHostMemoryAdapter,
    private val fileSystem: FileSystem,
) : WasiMemoryReader {
    private val fallback = DefaultWasiMemoryReader(memory, fileSystem)
    private val supportsChannels = fileSystem.isOperationSupported(RunWithChannelFd)

    override fun read(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        iovecs: List<Iovec>,
    ): Either<ReadError, ULong> {
        val wasmMemory = memory.wasmMemory
        iovecs.forEach { wasmMemory.checkRange(it.buf, it.bufLen.toLong()) }

        // A fresh view lets NIO read into guest memory without copying through a temporary stream.
        // Native memory may have no ByteBuffer view. Non-file descriptors also use the fallback.
        val buffer = if (supportsChannels) memoryLibrary.asByteBuffer(wasmMemory) else null
        if (buffer == null || buffer.isReadOnly) {
            return fallback.read(fd, strategy, iovecs)
        }

        val operation = RunWithChannelFd(
            fd = fd,
            block = { result ->
                result.flatMap { channel ->
                    val buffers = Array(iovecs.size) { index ->
                        val vector = iovecs[index]
                        buffer.slice(vector.buf, vector.bufLen)
                    }
                    channel.nioRead(buffers, strategy)
                }
            },
            nonNioResourceFallback = { fallback.read(fd, strategy, iovecs) },
        )
        return fileSystem.execute(RunWithChannelFd.key(), operation).mapLeft { it as ReadError }
    }
}
