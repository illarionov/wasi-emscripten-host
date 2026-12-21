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
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter
import at.released.weh.wasi.preview1.memory.read
import at.released.weh.wasi.preview1.memory.write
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
    return DirectWasiMemoryReader { fd, strategy, vectors ->
        val array = adapter.memory.borrowForTransfer()
        if (array == null) {
            adapter.memory.checkRanges(vectors)
            return@DirectWasiMemoryReader fallback.read(fd, strategy, vectors)
        }
        val buffers = adapter.memory.bufferViews(array, vectors)
        fileSystem.execute(ReadFd, ReadFd(fd, buffers, strategy))
    }
}

internal fun createWriter(
    adapter: KwasmMemoryAdapter,
    fileSystem: FileSystem,
): WasiMemoryWriter {
    val fallback = DefaultWasiMemoryWriter(adapter, fileSystem)
    return DirectWasiMemoryWriter { fd, strategy, vectors ->
        val array = adapter.memory.borrowForTransfer()
        if (array == null) {
            adapter.memory.checkRanges(vectors)
            return@DirectWasiMemoryWriter fallback.write(fd, strategy, vectors)
        }
        val buffers = adapter.memory.bufferViews(array, vectors)
        fileSystem.execute(WriteFd, WriteFd(fd, buffers, strategy))
    }
}

private fun MemoryInstance.checkRanges(vectors: WasiIoVectors) {
    for (index in 0 until vectors.size) {
        checkRange(vectors.address(index).toUInt().toLong(), vectors.length(index))
    }
}

private fun MemoryInstance.bufferViews(array: ByteArray, vectors: WasiIoVectors): List<FileSystemByteBuffer> =
    List(vectors.size) { index ->
        val address = vectors.address(index)
        val length = vectors.length(index)
        checkRange(address.toUInt().toLong(), length)
        FileSystemByteBuffer(array, address, length)
    }
