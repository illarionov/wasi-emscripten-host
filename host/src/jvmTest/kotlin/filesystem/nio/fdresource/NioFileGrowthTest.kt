/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio.fdresource

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.fdresource.nio.NioFileChannel
import at.released.weh.filesystem.fdresource.nio.nioFallocate
import at.released.weh.filesystem.fdresource.nio.truncate
import at.released.weh.filesystem.fdrights.FdRightsBlock.Companion.FILE_BASE_RIGHTS_BLOCK
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.FBIG
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.nio.NioFileSystem
import at.released.weh.filesystem.op.fallocate.FallocateFd
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.truncate.TruncateFd
import at.released.weh.filesystem.path.real.nio.NioRealPath.NioRealPathFactory
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.filesystem.testutil.readFileContentToString
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.ReadableByteChannel
import java.nio.channels.WritableByteChannel
import java.nio.file.Paths
import java.nio.file.StandardOpenOption.WRITE
import java.util.concurrent.locks.ReentrantLock
import kotlin.test.Test
import kotlin.test.fail

class NioFileGrowthTest : BaseFileSystemIntegrationTest() {
    @Test
    fun the_zero_fill_limit_should_apply_only_to_bytes_written_per_call() {
        val file = tempFolder.createTestFile("file", "inside")
        DefaultTestFileSystem(NioFileSystem) {
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(tempFolder.absolutePath().asString())
            engine { maxZeroFillBytesPerOperation = 3 }
        }.use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(file)).getOrElse { fail(it.message) }

            // Reject both requests before writing any bytes.
            assertThat(fs.execute(FallocateFd, FallocateFd(fd, 0, 10)).leftOrNull()?.errno).isEqualTo(FBIG)
            assertThat(fs.execute(TruncateFd, TruncateFd(fd, 10)).leftOrNull()?.errno).isEqualTo(FBIG)
            assertThat(tempFolder.readFileContentToString("file")).isEqualTo("inside")

            // Each request adds exactly three bytes, even though the allocation starts at offset zero.
            fs.execute(FallocateFd, FallocateFd(fd, 0, 9)).onLeft { fail(it.message) }
            fs.execute(TruncateFd, TruncateFd(fd, 12)).onLeft { fail(it.message) }
            assertThat(tempFolder.readFileContentToString("file")).isEqualTo("inside" + "\u0000".repeat(6))
        }
    }

    @Test
    fun allocating_on_a_closed_channel_should_return_badf() = withTestChannel { file, channel ->
        // The descriptor still exists, but the underlying channel is already closed.
        channel.close()
        assertThat(file.nioFallocate(0, 20).leftOrNull()?.errno).isEqualTo(BADF)
    }

    @Test
    fun repeated_zero_writes_should_stop_with_an_io_error() = withTestChannel { file, channel ->
        channel.writeLimit = { 0 }

        assertThat(file.nioFallocate(0, 20).leftOrNull()?.errno).isEqualTo(IO)
        assertThat(channel.sizeQueries).isEqualTo(1)
        assertThat(channel.writes).isEqualTo(3)
        assertThat(channel.position()).isEqualTo(2)
        assertThat(tempFolder.readFileContentToString("file")).isEqualTo("inside")
    }

    @Test
    fun a_stall_after_a_short_write_should_preserve_the_partial_write() = withTestChannel { file, channel ->
        channel.writeLimit = { attempt -> if (attempt == 1) 3 else 0 }

        // A failed extension can leave bytes already written, but must preserve the cursor.
        assertThat(file.truncate(20).leftOrNull()?.errno).isEqualTo(IO)
        assertThat(channel.position()).isEqualTo(2)
        assertThat(tempFolder.readFileContentToString("file")).isEqualTo("inside" + "\u0000".repeat(3))
    }

    @Test
    fun short_writes_should_resume_at_the_first_unwritten_byte() = withTestChannel { file, channel ->
        // Alternate temporary stalls with writes of at most three bytes.
        channel.writeLimit = { attempt -> if (attempt % 2 == 1) 0 else 3 }

        file.truncate(20).onLeft { fail(it.message) }

        assertThat(channel.sizeQueries).isEqualTo(1)
        assertThat(channel.position()).isEqualTo(2)
        assertThat(tempFolder.readFileContentToString("file")).isEqualTo("inside" + "\u0000".repeat(14))
    }

    private fun withTestChannel(test: (NioFileChannel, TestFileChannel) -> Unit) {
        val path = Paths.get(tempFolder.createTestFile("file", "inside").toString())
        TestFileChannel(FileChannel.open(path, WRITE)).use { channel ->
            channel.position(2)
            val file = NioFileChannel(
                path = NioRealPathFactory().create(path),
                channel = channel,
                fdFlags = 0,
                rights = FILE_BASE_RIGHTS_BLOCK,
                fdresourceLock = ReentrantLock(),
            )
            test(file, channel)
        }
    }

    private class TestFileChannel(private val delegate: FileChannel) : FileChannel() {
        var writes = 0
        var sizeQueries = 0
        var writeLimit: (Int) -> Int = { Int.MAX_VALUE }

        override fun write(src: ByteBuffer, position: Long): Int {
            writes++
            check(writes <= 32) { "Too many write attempts" }
            val limit = writeLimit(writes)
            if (limit == 0) return 0
            src.limit(src.position() + minOf(limit, src.remaining()))
            return delegate.write(src, position)
        }

        override fun size(): Long {
            sizeQueries++
            return delegate.size()
        }

        override fun position() = delegate.position()
        override fun implCloseChannel() = delegate.close()
        override fun position(newPosition: Long) = apply { delegate.position(newPosition) }
        override fun read(dst: ByteBuffer) = error("unused")
        override fun write(src: ByteBuffer) = error("unused")
        override fun read(dst: ByteBuffer, position: Long) = error("unused")
        override fun read(dsts: Array<out ByteBuffer>, offset: Int, length: Int) = error("unused")
        override fun write(srcs: Array<out ByteBuffer>, offset: Int, length: Int) = error("unused")
        override fun truncate(size: Long) = apply { delegate.truncate(size) }
        override fun force(metaData: Boolean) = error("unused")
        override fun transferTo(position: Long, count: Long, target: WritableByteChannel) = error("unused")
        override fun transferFrom(src: ReadableByteChannel, position: Long, count: Long) = error("unused")
        override fun map(mode: MapMode, position: Long, size: Long) = error("unused")
        override fun lock(position: Long, size: Long, shared: Boolean) = error("unused")
        override fun tryLock(position: Long, size: Long, shared: Boolean) = error("unused")
    }
}
