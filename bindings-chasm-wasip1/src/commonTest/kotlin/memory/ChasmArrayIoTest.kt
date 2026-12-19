/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import arrow.core.right
import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.index
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isSameInstanceAs
import assertk.assertions.isZero
import assertk.assertions.prop
import assertk.assertions.single
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.filesystem.test.fixtures.TestFileSystem
import at.released.weh.wasi.preview1.type.Ciovec
import at.released.weh.wasi.preview1.type.Iovec
import io.github.charlietap.chasm.host.ByteArrayHostMemory
import io.github.charlietap.chasm.host.HostMemory
import io.github.charlietap.chasm.host.UnsafeHostApi
import kotlin.test.Test

@OptIn(UnsafeHostApi::class)
class ChasmArrayIoTest {
    @Test
    fun fileSystemReceivesGuestArrayForBothDirections() = withCallerMemory { caller, _ ->
        // Some targets use mapped memory. Supply array storage explicitly to exercise this API on every target.
        val guestArray = ByteArray(32)
        val memory = CallerMemory(ArrayMemory(caller.memory, guestArray, byteSize = 16))
        val fs = TestFileSystem()
        fs.onOperation(ReadFd) { request ->
            val destination = request.iovecs.single()
            assertThat(destination.array).isSameInstanceAs(guestArray)
            destination.array[destination.offset] = 42
            1UL.right()
        }
        fs.onOperation(WriteFd) { request ->
            assertThat(request.cIovecs).single().all {
                prop(FileSystemByteBuffer::array).isSameInstanceAs(guestArray)
                prop(FileSystemByteBuffer::offset).isEqualTo(10)
                prop(FileSystemByteBuffer::length).isEqualTo(1)
            }
            1UL.right()
        }
        val reader = memory.wasiReader(fs)
        val writer = memory.wasiWriter(fs)

        val bytesRead = reader.read(0, CurrentPosition, listOf(Iovec(10, 1)))

        assertThat(bytesRead).isEqualTo(1UL.right())
        assertThat(guestArray).index(10).isEqualTo(42.toByte())

        val bytesWritten = writer.write(1, CurrentPosition, listOf(Ciovec(10, 1)))

        assertThat(bytesWritten).isEqualTo(1UL.right())
    }

    @Test
    fun reusedHandlerBorrowsCurrentStorageForEveryRead() = withCallerMemory { caller, _ ->
        val original = ByteArray(16)
        val storage = ArrayMemory(caller.memory, original, byteSize = 16)
        val memory = CallerMemory(storage)
        val fs = TestFileSystem()
        fs.onOperation(ReadFd) { request ->
            val destination = request.iovecs.single()
            destination.array[destination.offset] = 42
            1UL.right()
        }
        val reader = memory.wasiReader(fs)

        reader.read(0, CurrentPosition, listOf(Iovec(0, 1)))
        assertThat(original).index(0).isEqualTo(42.toByte())

        // Chasm can replace the backing array without replacing the HostMemory object.
        val replacement = original.copyOf(32)
        storage.array = replacement
        val reused = memory.wasiReader(fs)

        reused.read(0, CurrentPosition, listOf(Iovec(1, 1)))

        assertThat(reused).isSameInstanceAs(reader)
        assertThat(original).index(1).isZero()
        assertThat(replacement).index(1).isEqualTo(42.toByte())
    }

    @Test
    fun spareCapacityIsOutsideTheGuestAddressSpace() = withCallerMemory { caller, _ ->
        val guestArray = ByteArray(32)
        val memory = CallerMemory(ArrayMemory(caller.memory, guestArray, byteSize = 16))
        val writer = memory.wasiWriter(TestFileSystem())
        val extendsIntoSpareCapacity = Ciovec(15, 2)

        val failure = assertFailure { writer.write(1, CurrentPosition, listOf(extendsIntoSpareCapacity)) }

        failure.isInstanceOf(IllegalStateException::class)
    }

    private class ArrayMemory(
        delegate: HostMemory,
        var array: ByteArray,
        override val byteSize: Int,
    ) : ByteArrayHostMemory, HostMemory by delegate {
        override fun unsafeBorrowByteArray(): ByteArray = array
    }
}
