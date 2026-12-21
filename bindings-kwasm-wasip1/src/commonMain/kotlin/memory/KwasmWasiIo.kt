/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.memory

import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DefaultWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import io.heapy.kwasm.MemoryInstance

// Borrowing lets the file system transfer data directly to and from guest buffers.
// Growth can replace the array or switch to paged storage. Never retain a borrow across calls.
private fun MemoryInstance.borrowForTransfer(): ByteArray? {
    if (byteSize > MemoryInstance.MAX_CONTIGUOUS_BYTES) {
        return null
    }
    return try {
        borrowBytes()
    } catch (_: IllegalStateException) {
        // Restored snapshots can use paged storage even below the usual size limit.
        null
    }
}

internal fun createReader(
    adapter: KwasmMemoryAdapter,
    fileSystem: FileSystem,
): WasiMemoryReader {
    val fallback = DefaultWasiMemoryReader(adapter, fileSystem)
    return WasiMemoryReader { fd, strategy, vectors ->
        // Validate every vector before the file descriptor position can change.
        vectors.forEach { adapter.memory.checkRange(it.buf.toUInt().toLong(), it.bufLen) }
        val array = adapter.memory.borrowForTransfer()
            ?: return@WasiMemoryReader fallback.read(fd, strategy, vectors)
        val buffers = vectors.map { array.buffer(it.buf, it.bufLen) }
        fileSystem.execute(ReadFd, ReadFd(fd, buffers, strategy))
    }
}

internal fun createWriter(
    adapter: KwasmMemoryAdapter,
    fileSystem: FileSystem,
): WasiMemoryWriter {
    val fallback = DefaultWasiMemoryWriter(adapter, fileSystem)
    return WasiMemoryWriter { fd, strategy, vectors ->
        // Validate every vector before the file descriptor position can change.
        vectors.forEach { adapter.memory.checkRange(it.buf.toUInt().toLong(), it.bufLen) }
        val array = adapter.memory.borrowForTransfer()
            ?: return@WasiMemoryWriter fallback.write(fd, strategy, vectors)
        val buffers = vectors.map { array.buffer(it.buf, it.bufLen) }
        fileSystem.execute(WriteFd, WriteFd(fd, buffers, strategy))
    }
}

// Empty vectors can start immediately after the last byte.
private fun ByteArray.buffer(offset: Int, size: Int): FileSystemByteBuffer =
    FileSystemByteBuffer(
        array = this,
        offset = if (size == 0) {
            0
        } else {
            offset
        },
        length = size,
    )
