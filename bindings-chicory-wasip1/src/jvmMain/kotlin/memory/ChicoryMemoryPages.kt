/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.memory

import at.released.weh.bindings.chicory.ext.trySetAccessibleCompat
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.wasi.preview1.type.Ciovec
import at.released.weh.wasi.preview1.type.Iovec
import com.dylibso.chicory.runtime.ByteArrayMemory
import com.dylibso.chicory.runtime.ByteBufferMemory
import com.dylibso.chicory.runtime.Memory
import com.dylibso.chicory.runtime.Memory.PAGE_SIZE
import java.lang.reflect.Modifier
import java.nio.ByteBuffer

/**
 * Exposes slices of Wasm memory as [FileSystemByteBuffer]s for scatter/gather I/O.
 * Splitting a vector at page boundaries lets the file system use each page's backing
 * array directly, avoiding temporary arrays and copies of the vector's contents.
 *
 * Chicory 1.7.5 keeps a final page table and populates new entries on memory.grow().
 * [tryCreate] disables this optimization if it cannot access the private page table.
 * For example, JPMS can deny reflection when the runtime module does not open its package.
 * Security restrictions, obfuscation or a different Chicory layout can also prevent access.
 */
internal abstract class ChicoryMemoryPages private constructor(
    private val memory: Memory,
) {
    fun readBuffers(vectors: List<Iovec>): List<FileSystemByteBuffer>? =
        mapVectors(vectors, Iovec::buf, Iovec::bufLen)

    fun writeBuffers(vectors: List<Ciovec>): List<FileSystemByteBuffer>? =
        mapVectors(vectors, Ciovec::buf, Ciovec::bufLen)

    // Discard the whole mapping if even one vector needs the copying fallback.
    private inline fun <T> mapVectors(
        vectors: List<T>,
        addressOf: (T) -> Int,
        lengthOf: (T) -> Int,
    ): List<FileSystemByteBuffer>? {
        val memorySize = memory.pages().toLong() * PAGE_SIZE
        val buffers = ArrayList<FileSystemByteBuffer>(vectors.size)
        for (vector in vectors) {
            val address = addressOf(vector)
            val length = lengthOf(vector)
            if (address < 0 || length < 0 || address.toLong() + length > memorySize) {
                return null
            }
            if (!appendPageSlices(buffers, address, length)) {
                return null
            }
        }
        return buffers
    }

    private fun appendPageSlices(
        buffers: MutableList<FileSystemByteBuffer>,
        address: Int,
        length: Int,
    ): Boolean {
        var currentAddress = address
        var remaining = length
        while (remaining > 0) {
            val pageIndex = currentAddress / PAGE_SIZE
            val offsetInPage = currentAddress % PAGE_SIZE
            val sliceLength = minOf(remaining, PAGE_SIZE - offsetInPage)
            val buffer = slice(pageIndex, offsetInPage, sliceLength) ?: return false
            buffers.add(buffer)

            currentAddress += sliceLength
            remaining -= sliceLength
        }
        return true
    }

    protected abstract fun slice(index: Int, offset: Int, size: Int): FileSystemByteBuffer?

    private class ByteArrayPages(
        memory: ByteArrayMemory,
        private val pages: Array<out ByteArray?>,
    ) : ChicoryMemoryPages(memory) {
        override fun slice(index: Int, offset: Int, size: Int): FileSystemByteBuffer? {
            val page = pages.getOrNull(index)?.takeIf { it.size == PAGE_SIZE } ?: return null
            return FileSystemByteBuffer(page, offset, size)
        }
    }

    private class ByteBufferPages(
        memory: ByteBufferMemory,
        private val pages: Array<out ByteBuffer?>,
    ) : ChicoryMemoryPages(memory) {
        override fun slice(index: Int, offset: Int, size: Int): FileSystemByteBuffer? {
            val page = pages.getOrNull(index) ?: return null

            // Direct and read-only ByteBuffers do not expose a writable backing array.
            if (!page.hasArray() || page.limit() != PAGE_SIZE) {
                return null
            }

            return FileSystemByteBuffer(
                array = page.array(),
                offset = page.arrayOffset() + offset,
                length = size,
            )
        }
    }

    companion object {
        fun tryCreate(memory: Memory): ChicoryMemoryPages? = when (memory) {
            is ByteArrayMemory -> memory.pageTable(Array<ByteArray>::class.java)?.let { ByteArrayPages(memory, it) }
            is ByteBufferMemory -> memory.pageTable(Array<ByteBuffer>::class.java)?.let { ByteBufferPages(memory, it) }
            else -> null
        }

        @Suppress("SwallowedException")
        private fun <T> Memory.pageTable(expectedType: Class<T>): T? {
            return try {
                val field = javaClass.getDeclaredField("pages")
                val stable = Modifier.isFinal(field.modifiers) && !Modifier.isStatic(field.modifiers)
                if (field.type != expectedType || !stable || !field.trySetAccessibleCompat()) {
                    return null
                }
                expectedType.cast(field.get(this))
            } catch (ex: ReflectiveOperationException) {
                null
            } catch (ex: SecurityException) {
                null
            }
        }
    }
}
