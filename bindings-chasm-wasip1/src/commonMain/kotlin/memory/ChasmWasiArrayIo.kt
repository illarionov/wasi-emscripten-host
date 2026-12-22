/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasi.preview1.memory.read
import at.released.weh.wasi.preview1.memory.write
import io.github.charlietap.chasm.host.ByteArrayHostMemory
import io.github.charlietap.chasm.host.UnsafeHostApi

internal fun createArrayReader(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryReader,
): WasiMemoryReader {
    val storage = caller.memory as? ByteArrayHostMemory ?: return fallback
    return DirectWasiMemoryReader { fd, strategy, vectors ->
        val array = storage.borrowArray() ?: return@DirectWasiMemoryReader fallback.read(fd, strategy, vectors)
        val buffers = caller.arrayViews(array, vectors)
        fileSystem.execute(ReadFd, ReadFd(fd, buffers, strategy))
    }
}

internal fun createArrayWriter(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryWriter,
): WasiMemoryWriter {
    val storage = caller.memory as? ByteArrayHostMemory ?: return fallback
    return DirectWasiMemoryWriter { fd, strategy, vectors ->
        val array = storage.borrowArray() ?: return@DirectWasiMemoryWriter fallback.write(fd, strategy, vectors)
        val buffers = caller.arrayViews(array, vectors)
        fileSystem.execute(WriteFd, WriteFd(fd, buffers, strategy))
    }
}

// Growth can replace the backing array. Borrow it only for the current transfer.
@OptIn(UnsafeHostApi::class)
private fun ByteArrayHostMemory.borrowArray(): ByteArray? =
    tryChasmApi { unsafeBorrowByteArray() }?.takeIf { it.size >= byteSize }

private fun CallerMemory.arrayViews(array: ByteArray, vectors: WasiIoVectors): List<FileSystemByteBuffer> =
    List(vectors.size) { index ->
        val address = vectors.address(index)
        val length = vectors.length(index)
        // Guest range validation is required because the borrowed array may extend beyond guest memory.
        checkRange(address, length.toLong())
        FileSystemByteBuffer(array, address, length)
    }
