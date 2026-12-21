/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.memory

import arrow.core.Either
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.error.ReadError
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryReader
import at.released.weh.wasi.preview1.memory.DirectWasiMemoryWriter
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import com.dylibso.chicory.runtime.Memory

/**
 * Reads and writes WASI vectors directly in Chicory's memory pages when possible.
 * This avoids copying data between Wasm memory and temporary file system buffers.
 *
 * If [ChicoryMemoryPages] cannot access the page table or map every vector, the entire
 * request falls back to copying through [Memory.write] or [Memory.readBytes]. We choose
 * the path before starting I/O so a partial transfer is never repeated.
 */
internal class ChicoryWasiMemoryOperations(
    private val memory: Memory,
    private val fileSystem: FileSystem,
) : DirectWasiMemoryWriter, DirectWasiMemoryReader {
    private val pages = ChicoryMemoryPages.tryCreate(memory)

    override fun read(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        vectors: WasiIoVectors,
    ): Either<ReadError, ULong> {
        // Try page slices first so the file system can write directly into Wasm memory without temporary arrays.
        pages?.mapVectors(vectors)?.let { direct: List<FileSystemByteBuffer> ->
            return fileSystem.execute(
                operation = ReadFd,
                input = ReadFd(fd, direct, strategy),
            )
        }

        // If any slice is unavailable, read into temporary arrays and copy the data through Chicory's public API.
        val memorySize = memory.pages().toLong() * Memory.PAGE_SIZE
        // Keep the destination addresses before copying. A destination can overlap the iovec table.
        val destinations = IntArray(vectors.size)
        val buffers = List(vectors.size) { index ->
            val address = vectors.address(index)
            val length = vectors.length(index)
            require(address >= 0 && length >= 0 && address.toLong() + length <= memorySize) {
                "Out of bounds memory access"
            }
            destinations[index] = address
            FileSystemByteBuffer(ByteArray(length))
        }
        return fileSystem.execute(
            operation = ReadFd,
            input = ReadFd(fd, buffers, strategy),
        ).onRight { bytesRead ->
            copyBytesReadToWasmMemory(
                sourceBuffers = buffers,
                destinations = destinations,
                bytesRead = bytesRead,
            )
        }
    }

    override fun write(
        @IntFileDescriptor fd: FileDescriptor,
        strategy: ReadWriteStrategy,
        vectors: WasiIoVectors,
    ): Either<WriteError, ULong> {
        // Try page slices first so the file system can read Wasm memory without copying it into temporary arrays.
        pages?.mapVectors(vectors)?.let { direct: List<FileSystemByteBuffer> ->
            return fileSystem.execute(
                operation = WriteFd,
                input = WriteFd(fd, direct, strategy),
            )
        }

        // If any slice is unavailable, copy all vectors through Chicory's public API.
        val buffers = List(vectors.size) { index ->
            FileSystemByteBuffer(memory.readBytes(vectors.address(index), vectors.length(index)))
        }
        return fileSystem.execute(
            operation = WriteFd,
            input = WriteFd(fd, buffers, strategy),
        )
    }

    /**
     * Copies exactly [bytesRead] bytes across the corresponding [sourceBuffers] and [destinations] in order.
     * After a short read, all guest memory beyond the last byte read stays unchanged.
     */
    private fun copyBytesReadToWasmMemory(
        sourceBuffers: List<FileSystemByteBuffer>,
        destinations: IntArray,
        bytesRead: ULong,
    ) {
        var remaining = bytesRead
        for (index in sourceBuffers.indices) {
            if (remaining == 0UL) {
                break
            }
            val buffer = sourceBuffers[index]
            val bytesToCopy = remaining.coerceAtMost(buffer.length.toULong())
            @Suppress("CommentWrapping")
            memory.write(
                /* addr = */ destinations[index],
                /* data = */ buffer.array,
                /* offset = */ buffer.offset,
                /* size = */ bytesToCopy.toInt(),
            )
            remaining -= bytesToCopy
        }
    }
}
