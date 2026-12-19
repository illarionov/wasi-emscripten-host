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
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import io.github.charlietap.chasm.host.ByteArrayHostMemory
import io.github.charlietap.chasm.host.UnsafeHostApi

internal fun createArrayReader(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryReader,
): WasiMemoryReader {
    val storage = caller.memory as? ByteArrayHostMemory ?: return fallback
    return WasiMemoryReader { fd, strategy, iovecs ->
        val array = storage.borrowArray() ?: return@WasiMemoryReader fallback.read(fd, strategy, iovecs)
        val buffers = iovecs.map { array.slice(it.buf, it.bufLen) }
        fileSystem.execute(ReadFd, ReadFd(fd, buffers, strategy))
    }
}

internal fun createArrayWriter(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryWriter,
): WasiMemoryWriter {
    val storage = caller.memory as? ByteArrayHostMemory ?: return fallback
    return WasiMemoryWriter { fd, strategy, cioVecs ->
        val array = storage.borrowArray() ?: return@WasiMemoryWriter fallback.write(fd, strategy, cioVecs)
        val buffers = cioVecs.map { array.slice(it.buf, it.bufLen) }
        fileSystem.execute(WriteFd, WriteFd(fd, buffers, strategy))
    }
}

// Growth can replace the backing array. Borrow it only for the current transfer.
@OptIn(UnsafeHostApi::class)
private fun ByteArrayHostMemory.borrowArray(): ByteArray? =
    tryChasmApi { unsafeBorrowByteArray() }?.takeIf { it.size >= byteSize }

// An empty vector may start one byte past the last valid array index.
private fun ByteArray.slice(offset: Int, size: Int): FileSystemByteBuffer =
    FileSystemByteBuffer(
        array = this,
        offset = if (size == 0) 0 else offset,
        length = size,
    )
