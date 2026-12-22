/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import arrow.core.flatMap
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.error.ReadError
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.fdresource.nio.nioRead
import at.released.weh.filesystem.fdresource.nio.nioWrite
import at.released.weh.filesystem.nio.op.RunWithChannelFd
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasi.preview1.memory.read
import at.released.weh.wasi.preview1.memory.write
import io.github.charlietap.chasm.host.ByteBufferHostMemory
import io.github.charlietap.chasm.host.UnsafeHostApi
import java.nio.ByteBuffer

internal actual fun createDirectReader(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryReader,
): WasiMemoryReader {
    val storage = caller.memory as? ByteBufferHostMemory
    if (storage == null) {
        return createArrayReader(caller, fileSystem, fallback)
    } else if (!fileSystem.isOperationSupported(RunWithChannelFd)) {
        return fallback
    }

    return DirectWasiMemoryReader { fd, strategy, vectors ->
        val buffer = storage.borrowBuffer() ?: return@DirectWasiMemoryReader fallback.read(fd, strategy, vectors)
        val operation = RunWithChannelFd(
            fd = fd,
            block = { result ->
                result.flatMap { channel ->
                    if (vectors.size == 1) {
                        channel.nioRead(caller.view(buffer, vectors, 0), strategy)
                    } else {
                        val buffers = Array(vectors.size) { index -> caller.view(buffer, vectors, index) }
                        channel.nioRead(buffers, strategy)
                    }
                }
            },
            nonNioResourceFallback = { fallback.read(fd, strategy, vectors) },
        )
        fileSystem.execute(RunWithChannelFd.key(), operation).mapLeft { it as ReadError }
    }
}

internal actual fun createDirectWriter(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryWriter,
): WasiMemoryWriter {
    val storage = caller.memory as? ByteBufferHostMemory
    if (storage == null) {
        return createArrayWriter(caller, fileSystem, fallback)
    } else if (!fileSystem.isOperationSupported(RunWithChannelFd)) {
        return fallback
    }

    return DirectWasiMemoryWriter { fd, strategy, vectors ->
        val buffer = storage.borrowBuffer() ?: return@DirectWasiMemoryWriter fallback.write(fd, strategy, vectors)
        val operation = RunWithChannelFd(
            fd = fd,
            block = { result ->
                result.flatMap { channel ->
                    if (vectors.size == 1) {
                        channel.nioWrite(caller.view(buffer, vectors, 0), strategy)
                    } else {
                        val buffers = Array(vectors.size) { index -> caller.view(buffer, vectors, index) }
                        channel.nioWrite(buffers, strategy)
                    }
                }
            },
            nonNioResourceFallback = { fallback.write(fd, strategy, vectors) },
        )
        fileSystem.execute(RunWithChannelFd.key(), operation).mapLeft { it as WriteError }
    }
}

// Growth can replace the buffer. Borrow a fresh view for each synchronous transfer.
@OptIn(UnsafeHostApi::class)
private fun ByteBufferHostMemory.borrowBuffer(): ByteBuffer? =
    tryChasmApi { unsafeBorrowByteBuffer() }?.takeIf { !it.isReadOnly && it.limit() >= byteSize }

private fun CallerMemory.view(buffer: ByteBuffer, vectors: WasiIoVectors, index: Int): ByteBuffer {
    val address = vectors.address(index)
    val length = vectors.length(index)
    // Guest range validation is required because slicing the borrowed buffer bypasses Chasm.
    checkRange(address, length.toLong())
    return buffer.sliceRange(address, length)
}

// Only the duplicate's position and limit may change. Chasm owns the original buffer.
private fun ByteBuffer.sliceRange(offset: Int, length: Int): ByteBuffer = duplicate().apply {
    limit(offset + length)
    position(offset)
}

// A different Chasm version may change or remove an @UnsafeHostApi borrowing method.
internal actual inline fun <T> tryChasmApi(block: () -> T): T? = try {
    block()
} catch (_: LinkageError) {
    null
} catch (_: UnsupportedOperationException) {
    null
}
