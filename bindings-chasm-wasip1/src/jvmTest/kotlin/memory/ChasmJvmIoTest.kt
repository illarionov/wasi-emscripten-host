/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import arrow.core.getOrElse
import arrow.core.right
import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.bytes
import assertk.assertions.containsExactly
import assertk.assertions.extracting
import assertk.assertions.isEqualTo
import assertk.assertions.isSameInstanceAs
import assertk.assertions.prop
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.op.FileSystemOperation
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDWR
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.Position
import at.released.weh.filesystem.test.fixtures.TestFileSystem
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.preview1.memory.WasiIoVectors
import at.released.weh.wasi.preview1.type.Ciovec
import at.released.weh.wasi.preview1.type.Iovec
import io.github.charlietap.chasm.host.ByteBufferHostMemory
import io.github.charlietap.chasm.host.UnsafeHostApi
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test

@OptIn(UnsafeHostApi::class)
class ChasmJvmIoTest {
    @JvmField
    @Rule
    val folder = TemporaryFolder()

    @Test
    fun scatterReadAndPositionedWriteUseBorrowedBuffer() = withCallerMemory { caller, _ ->
        val file = folder.newFile().toPath()
        file.writeText("abcd")
        val hostMemory = caller.memory as ByteBufferHostMemory
        val buffer = hostMemory.unsafeBorrowByteBuffer()
        val initialPosition = buffer.position()
        val initialLimit = buffer.limit()
        val initialOrder = buffer.order()
        val memory = CallerMemory(NoCopyMemory(hostMemory))
        withOpenFile(file) { fd, fs ->
            caller.write(30, "....".encodeToByteArray(), 0, 4)
            val destinations = listOf(Iovec(10, 2), Iovec(30, 4))

            val bytesRead = memory.wasiReader(fs).read(fd, CurrentPosition, destinations)

            assertThat(bytesRead).isEqualTo(4UL.right())
            assertThat(destinations).extracting(caller::text).containsExactly("ab", "cd..")

            val sources = listOf(Ciovec(30, 2), Ciovec(10, 2))
            val bytesWritten = memory.wasiWriter(fs).write(fd, Position(0), sources)

            assertThat(bytesWritten).isEqualTo(4UL.right())
            assertThat(file).bytes().isEqualTo("cdab".encodeToByteArray())
            assertThat(buffer).all {
                prop(ByteBuffer::position).isEqualTo(initialPosition)
                prop(ByteBuffer::limit).isEqualTo(initialLimit)
                prop(ByteBuffer::order).isEqualTo(initialOrder)
            }
        }
    }

    @Test
    fun scatterReadResolvesAllDescriptorsBeforeWritingGuestMemory() = withCallerMemory { caller, _ ->
        val file = folder.newFile().toPath()
        file.writeText("abcd")
        val memory = CallerMemory(NoCopyMemory(caller.memory as ByteBufferHostMemory))
        val tableAddress = 8
        val secondDescriptor = 16
        val secondDestination = 32
        // The first destination overlaps the descriptor for the second destination.
        with(memory) {
            writeI32(tableAddress, secondDescriptor)
            writeI32(tableAddress + Int.SIZE_BYTES, 2)
            writeI32(secondDescriptor, secondDestination)
            writeI32(secondDescriptor + Int.SIZE_BYTES, 2)
        }
        val vectors = WasiIoVectors(memory, tableAddress, 2)

        withOpenFile(file) { fd, fs ->
            val bytesRead = memory.wasiReader(fs).read(fd, CurrentPosition, vectors)

            assertThat(bytesRead).isEqualTo(4UL.right())
            assertThat(listOf(Iovec(secondDescriptor, 2), Iovec(secondDestination, 2)))
                .extracting(caller::text).containsExactly("ab", "cd")
        }
    }

    @Test
    fun positionedReadLeavesFilePositionUnchangedForGatherWrite() = withCallerMemory { caller, _ ->
        val file = folder.newFile().toPath()
        file.writeText(".abcd.")
        val memory = CallerMemory(NoCopyMemory(caller.memory as ByteBufferHostMemory))
        withOpenFile(file) { fd, fs ->
            val destinations = listOf(Iovec(10, 2), Iovec(30, 2))

            val bytesRead = memory.wasiReader(fs).read(fd, Position(1), destinations)

            assertThat(bytesRead).isEqualTo(4UL.right())
            assertThat(destinations).extracting(caller::text).containsExactly("ab", "cd")

            // The read used an explicit offset. The next write still starts at byte zero.
            val sources = listOf(Ciovec(30, 2), Ciovec(10, 2))
            val bytesWritten = memory.wasiWriter(fs).write(fd, CurrentPosition, sources)

            assertThat(bytesWritten).isEqualTo(4UL.right())
            assertThat(file).bytes().isEqualTo("cdabd.".encodeToByteArray())
        }
    }

    @Test
    fun fileSystemErrorsDuringSetupPropagateToTheCaller() = withCallerMemory { caller, _ ->
        val failure = UnsupportedOperationException("Cannot query file system capabilities")
        val fs = object : TestFileSystem() {
            override fun isOperationSupported(operation: FileSystemOperation<*, *, *>): Boolean = throw failure
        }

        assertFailure { caller.wasiReader(fs) }.isSameInstanceAs(failure)
        assertFailure { caller.wasiWriter(fs) }.isSameInstanceAs(failure)
    }

    @Test
    fun missingBorrowMethodFallsBackToCopying() = withCallerMemory { caller, _ ->
        val incompatible = object : ByteBufferHostMemory by (caller.memory as ByteBufferHostMemory) {
            override fun unsafeBorrowByteBuffer(): ByteBuffer = throw NoSuchMethodError()
        }
        EmbedderHost { stdin = TestSourceProvider("abc") }.use { host ->
            val reader = CallerMemory(incompatible).wasiReader(host.fileSystem)
            caller.write(20, "..".encodeToByteArray(), 0, 2)
            val destinations = listOf(Iovec(8, 2), Iovec(20, 2))

            val bytesRead = reader.read(0, CurrentPosition, destinations)

            assertThat(bytesRead).isEqualTo(3UL.right())
            assertThat(destinations).extracting(caller::text).containsExactly("ab", "c.")
        }
    }

    private fun withOpenFile(
        file: Path,
        block: (FileDescriptor, FileSystem) -> Unit,
    ) {
        EmbedderHost {
            fileSystem { addPreopenedDirectory(folder.root.absolutePath, "/data") }
        }.use { host ->
            val open = Open(file.fileName.toString().toVirtualPath(), DirectoryFd(3), O_RDWR, 0)
            val fd = host.fileSystem.execute(Open, open).getOrElse { error("Cannot open file: $it") }
            block(fd, host.fileSystem)
        }
    }

    // Fail if a test silently takes the copying path instead of using the NIO channel.
    private class NoCopyMemory(delegate: ByteBufferHostMemory) : ByteBufferHostMemory by delegate {
        override fun read(buffer: ByteArray, memoryPointer: Int, bytesToRead: Int, bufferPointer: Int): ByteArray =
            error("Unexpected copy from guest")

        override fun write(memoryPointer: Int, buffer: ByteArray, bufferPointer: Int, bytesToWrite: Int) =
            error("Unexpected copy to guest")
    }
}
