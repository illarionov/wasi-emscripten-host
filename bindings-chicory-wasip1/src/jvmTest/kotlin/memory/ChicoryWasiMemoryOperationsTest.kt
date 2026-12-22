/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.memory

import arrow.core.right
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.extracting
import assertk.assertions.index
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.test.fixtures.stdio.TestSinkProvider
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.type.Ciovec
import com.dylibso.chicory.runtime.ByteArrayMemory
import com.dylibso.chicory.runtime.ByteBufferMemory
import com.dylibso.chicory.runtime.Memory
import com.dylibso.chicory.runtime.Memory.PAGE_SIZE
import com.dylibso.chicory.wasm.types.MemoryLimits
import kotlin.test.Test

private const val LAST_BYTE_OF_FIRST_PAGE = PAGE_SIZE - 1
private val LIMITS = MemoryLimits(1, 2)

class ChicoryWasiMemoryOperationsTest {
    @Test
    fun shortReadIntoByteArrayMemory() = checkShortRead(ByteArrayMemory(LIMITS))

    @Test
    fun shortReadIntoByteBufferMemory() = checkShortRead(ByteBufferMemory(LIMITS))

    @Test
    fun shortReadIntoCustomMemory() = checkShortRead(customMemory())

    @Test
    fun writeFromByteArrayMemory() = checkWriteAcrossPages(ByteArrayMemory(LIMITS))

    @Test
    fun writeFromByteBufferMemory() = checkWriteAcrossPages(ByteBufferMemory(LIMITS))

    @Test
    fun writeFromCustomMemory() = checkWriteAcrossPages(customMemory())

    @Test
    fun customMemoryDisablesDirectPageAccess() {
        val memory = customMemory()

        val pages = ChicoryMemoryPages.tryCreate(memory)

        assertThat(pages).isNull()
    }

    @Test
    fun invalidSecondVectorDiscardsTheWholeMapping() {
        val memory = ByteArrayMemory(LIMITS)
        val pages = ChicoryMemoryPages.tryCreate(memory)
        val tableAddress = 32
        with(memory) {
            writeI32(tableAddress, 0)
            writeI32(tableAddress + 4, 1)
            // The second page has not been allocated yet.
            writeI32(tableAddress + 8, LAST_BYTE_OF_FIRST_PAGE)
            writeI32(tableAddress + 12, 2)
        }
        val vectors = WasiIoVectors(ChicoryMemoryAdapter(memory), tableAddress, 2)

        val buffers = pages?.mapVectors(vectors)

        assertThat(pages).isNotNull()
        assertThat(buffers).isNull()
    }

    @Test
    fun byteArraySlicesReflectGuestWrites() = checkGuestWrite(ByteArrayMemory(LIMITS))

    @Test
    fun byteBufferSlicesReflectGuestWrites() = checkGuestWrite(ByteBufferMemory(LIMITS))

    @Test
    fun guestSeesWritesToNewByteArrayPage() = checkSliceWrite(ByteArrayMemory(LIMITS))

    @Test
    fun guestSeesWritesToNewByteBufferPage() = checkSliceWrite(ByteBufferMemory(LIMITS))

    private fun checkShortRead(memory: Memory) {
        EmbedderHost {
            stdin = TestSourceProvider("abcd")
        }.use { host ->
            val operations = ChicoryWasiMemoryOperations(
                memory = memory,
                fileSystem = host.fileSystem,
            )

            val initialContents = "...."
            val tableAddress = 0
            val secondDescriptor = 8
            with(memory) {
                // The adapter must see pages added after it was created.
                grow(1)
                writeString(LAST_BYTE_OF_FIRST_PAGE, initialContents)

                // The first read overwrites the start of the second descriptor.
                writeI32(tableAddress, secondDescriptor)
                writeI32(tableAddress + Int.SIZE_BYTES, 2)
                writeI32(secondDescriptor, LAST_BYTE_OF_FIRST_PAGE)
                writeI32(secondDescriptor + Int.SIZE_BYTES, 4)
            }
            val destinations = WasiIoVectors(ChicoryMemoryAdapter(memory), tableAddress, 2)

            val bytesRead = operations.read(
                fd = 0,
                strategy = CurrentPosition,
                vectors = destinations,
            )

            assertThat(bytesRead).isEqualTo(4uL.right())
            assertThat(memory.readString(secondDescriptor, 2)).isEqualTo("ab")

            // Only two bytes remain in stdin. The last two dots must survive the short read.
            assertThat(memory.readString(LAST_BYTE_OF_FIRST_PAGE, 4)).isEqualTo("cd..")
        }
    }

    private fun checkWriteAcrossPages(memory: Memory) {
        val output = TestSinkProvider()
        EmbedderHost {
            stdout = output
        }.use { host ->
            val operations = ChicoryWasiMemoryOperations(memory, host.fileSystem)

            with(memory) {
                grow(1)
                writeString(0, "ab")
                writeString(LAST_BYTE_OF_FIRST_PAGE, "cd")
            }

            // Write the cross-page slice first to check that vector order is preserved.
            val bytesWritten = operations.write(
                fd = 1,
                strategy = CurrentPosition,
                cioVecs = listOf(
                    Ciovec(buf = LAST_BYTE_OF_FIRST_PAGE, bufLen = 2),
                    Ciovec(buf = 0, bufLen = 2),
                ),
            )

            assertThat(bytesWritten).isEqualTo(4uL.right())
            assertThat(output.readContent()).isEqualTo("cdab")
        }
    }

    private fun checkGuestWrite(memory: Memory) {
        withMappedPages(memory) { firstPage, secondPage ->
            // Write after mapping so a stale copy of either page would fail the test.
            memory.writeString(LAST_BYTE_OF_FIRST_PAGE, "abc")

            assertThat(firstPage.array).index(firstPage.offset).isEqualTo('a'.code.toByte())
            assertThat(secondPage.array).index(secondPage.offset).isEqualTo('b'.code.toByte())
        }
    }

    private fun checkSliceWrite(memory: Memory) {
        withMappedPages(memory) { _, secondPage ->
            memory.writeString(LAST_BYTE_OF_FIRST_PAGE, "abc")

            secondPage.array[secondPage.offset] = 'x'.code.toByte()

            assertThat(memory.readString(LAST_BYTE_OF_FIRST_PAGE, 3)).isEqualTo("axc")
        }
    }

    private fun withMappedPages(
        memory: Memory,
        block: (FileSystemByteBuffer, FileSystemByteBuffer) -> Unit,
    ) {
        val pages = ChicoryMemoryPages.tryCreate(memory)
        val previousPageCount = memory.grow(1)
        val endOfMemory = 2 * PAGE_SIZE
        val tableAddress = 32
        with(memory) {
            writeI32(tableAddress, LAST_BYTE_OF_FIRST_PAGE)
            writeI32(tableAddress + 4, 3)
            // An empty vector at the end of memory must not require a third page.
            writeI32(tableAddress + 8, endOfMemory)
            writeI32(tableAddress + 12, 0)
        }
        val vectors = WasiIoVectors(ChicoryMemoryAdapter(memory), tableAddress, 2)

        val slices = pages?.mapVectors(vectors)

        assertThat(pages).isNotNull()
        assertThat(previousPageCount).isEqualTo(1)
        assertThat(slices).isNotNull().given { buffers: List<FileSystemByteBuffer> ->
            assertThat(buffers).extracting(FileSystemByteBuffer::length).containsExactly(1, 2)
            block(buffers[0], buffers[1])
        }
    }

    private fun customMemory(): Memory = object : Memory by ByteArrayMemory(LIMITS) {}
}
