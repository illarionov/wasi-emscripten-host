/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio.fdresource

import arrow.core.right
import assertk.assertThat
import assertk.assertions.bytes
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isZero
import at.released.weh.filesystem.fdresource.nio.NioFileChannel
import at.released.weh.filesystem.fdresource.nio.nioRead
import at.released.weh.filesystem.fdresource.nio.nioWrite
import at.released.weh.filesystem.fdrights.FdRightsBlock.Companion.FILE_BASE_RIGHTS_BLOCK
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.Position
import at.released.weh.filesystem.path.real.nio.NioRealPath.NioRealPathFactory
import kotlinx.atomicfu.locks.ReentrantLock
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import kotlin.io.path.writeText

class NioPositionedIoTest {
    @JvmField
    @Rule
    val folder = TemporaryFolder()

    @Test
    fun positionedWriteContinuesAfterSliceWithNonZeroOffset() {
        withTestFile("......") { file: NioFileChannel ->
            val source = ".ab.cd".encodeToByteArray()
            val slices = twoSlices(source)

            val bytesWritten = file.nioWrite(slices, Position(1))

            assertThat(bytesWritten).isEqualTo(4uL.right())
            assertThat(file.nioPath).isNotNull().bytes().isEqualTo(".abcd.".encodeToByteArray())
            assertThat(file.channel.position()).isZero()
        }
    }

    @Test
    fun positionedReadContinuesAfterSliceWithNonZeroOffset() {
        withTestFile(".abcd.") { file ->
            val destination = "......".encodeToByteArray()
            val slices = twoSlices(destination)

            val bytesRead = file.nioRead(slices, Position(1))

            assertThat(bytesRead).isEqualTo(4uL.right())
            assertThat(destination).isEqualTo(".ab.cd".encodeToByteArray())
            assertThat(file.channel.position()).isZero()
        }
    }

    // The first slice ends at index 3, but transferring just 2 bytes fills it.
    // The operation must then continue with the second slice.
    private fun twoSlices(data: ByteArray) = listOf(
        FileSystemByteBuffer(data, offset = 1, length = 2),
        FileSystemByteBuffer(data, offset = 4, length = 2),
    )

    private fun withTestFile(
        contents: String,
        block: (NioFileChannel) -> Unit,
    ) {
        val path = folder.newFile().toPath()
        path.writeText(contents)
        FileChannel.open(path, READ, WRITE).use { channel ->
            val file = NioFileChannel(
                path = NioRealPathFactory().create(path),
                channel = channel,
                fdFlags = 0,
                rights = FILE_BASE_RIGHTS_BLOCK,
                fdresourceLock = ReentrantLock(),
            )
            block(file)
        }
    }
}
