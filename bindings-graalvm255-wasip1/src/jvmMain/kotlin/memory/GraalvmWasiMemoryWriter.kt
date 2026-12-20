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
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasi.preview1.type.Ciovec

internal class GraalvmWasiMemoryWriter(
    private val memory: GraalvmWasmHostMemoryAdapter,
    private val fileSystem: FileSystem,
) : WasiMemoryWriter {
    private val fallback = DefaultWasiMemoryWriter(memory, fileSystem)
    private val supportsChannels = fileSystem.isOperationSupported(RunWithChannelFd)

    override fun write(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        cioVecs: List<Ciovec>,
    ): Either<WriteError, ULong> {
        val wasmMemory = memory.wasmMemory
        cioVecs.forEach { wasmMemory.checkRange(it.buf, it.bufLen.toLong()) }

        // A fresh view lets NIO write from guest memory without copying through a temporary stream.
        // Native memory may have no ByteBuffer view. Non-file descriptors also use the fallback.
        val buffer = if (supportsChannels) memoryLibrary.asByteBuffer(wasmMemory) else null
        if (buffer == null) {
            return fallback.write(fd, strategy, cioVecs)
        }

        val operation = RunWithChannelFd(
            fd = fd,
            block = { result ->
                result.flatMap { channel ->
                    val buffers = Array(cioVecs.size) { index ->
                        val vector = cioVecs[index]
                        buffer.slice(vector.buf, vector.bufLen)
                    }
                    channel.nioWrite(buffers, strategy)
                }
            },
            nonNioResourceFallback = { fallback.write(fd, strategy, cioVecs) },
        )
        return fileSystem.execute(RunWithChannelFd.key(), operation).mapLeft { it as WriteError }
    }
}
