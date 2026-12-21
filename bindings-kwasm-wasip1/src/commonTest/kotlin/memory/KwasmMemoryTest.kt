/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.memory

import arrow.core.right
import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isSameInstanceAs
import assertk.assertions.prop
import assertk.assertions.single
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.filesystem.test.fixtures.TestFileSystem
import at.released.weh.filesystem.test.fixtures.stdio.TestSinkProvider
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.memory.read
import at.released.weh.wasi.preview1.type.Ciovec
import at.released.weh.wasi.preview1.type.Iovec
import io.heapy.kwasm.ExecutionTrap
import io.heapy.kwasm.MemoryInstance
import io.heapy.kwasm.binary.Limits
import io.heapy.kwasm.binary.MemoryType
import kotlin.test.Test

class KwasmMemoryTest {
    @Test
    fun transfersBorrowTheArrayAfterGrowth() {
        val storage = MemoryInstance(MemoryType(Limits(1u, null)))
        val fs = TestFileSystem()
        val adapter = KwasmMemoryAdapter(storage, fs)
        val reader = adapter.reader
        val writer = adapter.writer
        val secondPage = MemoryInstance.PAGE_SIZE

        fs.onOperation(ReadFd) { request ->
            val destination = request.iovecs.single()
            assertThat(destination.array).isSameInstanceAs(storage.borrowBytes())
            destination.array[destination.offset] = 42
            1UL.right()
        }
        fs.onOperation(WriteFd) { request ->
            assertThat(request.cIovecs).single().all {
                prop(FileSystemByteBuffer::array).isSameInstanceAs(storage.borrowBytes())
                prop(FileSystemByteBuffer::offset).isEqualTo(secondPage)
                prop(FileSystemByteBuffer::length).isEqualTo(1)
            }
            1UL.right()
        }

        reader.read(0, CurrentPosition, listOf(Iovec(0, 1)))
        storage.grow(1)
        reader.read(0, CurrentPosition, listOf(Iovec(secondPage, 1)))
        val written = writer.write(1, CurrentPosition, listOf(Ciovec(secondPage, 1)))

        assertThat(written).isEqualTo(1UL.right())
        assertThat(storage.loadByte(secondPage.toLong())).isEqualTo(42)
    }

    @Test
    fun shortReadPreservesTailInContiguousMemory() = checkShortRead(paged = false)

    @Test
    fun shortReadPreservesTailAfterSwitchToPagedMemory() = checkShortRead(paged = true)

    @Test
    fun invalidLastVectorDoesNotConsumeInput() {
        EmbedderHost { stdin = TestSourceProvider("a") }.use { host ->
            val memory = MemoryInstance(MemoryType(Limits(1u, null)))
            val adapter = KwasmMemoryAdapter(memory, host.fileSystem)
            val reader = adapter.reader
            val tableAddress = 8
            val secondDescriptor = 16
            memory.storeI32(tableAddress.toLong(), 0)
            memory.storeI32(tableAddress.toLong() + Int.SIZE_BYTES, 1)
            memory.storeI32(secondDescriptor.toLong(), memory.byteSize.toInt())
            memory.storeI32(secondDescriptor.toLong() + Int.SIZE_BYTES, 1)
            val vectors = WasiIoVectors(adapter, tableAddress, 2)

            val failure = assertFailure { reader.read(0, CurrentPosition, vectors) }

            failure.isInstanceOf<ExecutionTrap>()

            reader.read(0, CurrentPosition, WasiIoVectors(adapter, tableAddress, 1))

            assertThat(memory.loadByte(0)).isEqualTo('a'.code)
        }
    }

    private fun checkShortRead(paged: Boolean) {
        val output = TestSinkProvider()
        EmbedderHost {
            stdin = TestSourceProvider("abcd")
            stdout = output
        }.use { host ->
            val storage = MemoryInstance(MemoryType(Limits(1u, null)))
            val adapter = KwasmMemoryAdapter(storage, host.fileSystem)
            val reader = adapter.reader
            val writer = adapter.writer
            if (paged) {
                storage.grow((MemoryInstance.MAX_CONTIGUOUS_BYTES / MemoryInstance.PAGE_SIZE).toLong())
            }
            val end = storage.byteSize.toInt()
            storage.store(end - 4L, "....".encodeToByteArray())
            val destinations = listOf(Iovec(8, 2), Iovec(end, 0), Iovec(end - 4, 4))

            val count = reader.read(0, CurrentPosition, destinations)

            // Only two bytes reach the last buffer. Its remaining dots must survive.
            assertThat(count).isEqualTo(4UL.right())
            assertThat(storage.load(end - 4L, 4).decodeToString()).isEqualTo("cd..")

            val sources = listOf(Ciovec(end - 4, 4), Ciovec(8, 2))
            val written = writer.write(1, CurrentPosition, sources)

            assertThat(written).isEqualTo(6UL.right())
            assertThat(output.readContent()).isEqualTo("cd..ab")
        }
    }
}
