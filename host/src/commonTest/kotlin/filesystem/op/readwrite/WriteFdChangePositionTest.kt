/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readwrite

import arrow.core.getOrElse
import arrow.core.right
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import kotlin.test.Test

public class WriteFdChangePositionTest : BaseFileSystemIntegrationTest() {
    @Test
    public fun readsAndWritesSlicesOfOneArrayWithAnEmptyVector() {
        val source = ".ab.cd".encodeToByteArray()
        val destination = "......".encodeToByteArray()
        // The empty vector starts at the end of the array, where there is no byte to pin.
        val sources = listOf(
            FileSystemByteBuffer(source, offset = 1, length = 2),
            FileSystemByteBuffer(source, offset = source.size, length = 0),
            FileSystemByteBuffer(source, offset = 4, length = 2),
        )
        val destinations = listOf(
            FileSystemByteBuffer(destination, offset = 4, length = 2),
            FileSystemByteBuffer(destination, offset = destination.size, length = 0),
            FileSystemByteBuffer(destination, offset = 1, length = 2),
        )
        createTestFileSystem().use { fileSystem ->
            val fd = fileSystem.execute(
                Open,
                Open(
                    path = "vectors".toVirtualPath(),
                    baseDirectory = BaseDirectory.CurrentWorkingDirectory,
                    openFlags = OpenFileFlag.O_CREAT or OpenFileFlag.O_RDWR,
                    fdFlags = 0,
                    mode = 0b110_000_000,
                ),
            ).getOrElse { error("Cannot open test file: $it") }

            val written = fileSystem.execute(WriteFd, WriteFd(fd, sources, ReadWriteStrategy.CurrentPosition))
            val read = fileSystem.execute(ReadFd, ReadFd(fd, destinations, ReadWriteStrategy.Position(0)))

            assertThat(listOf(written, read)).containsExactly(4UL.right(), 4UL.right())
            assertThat(destination.decodeToString()).isEqualTo(".cd.ab")
        }
    }

    @Test
    public fun write_with_empty_iovecs_should_check_fd() {
        val request = WriteFd(
            fd = -327542,
            cIovecs = emptyList(),
            strategy = ReadWriteStrategy.CurrentPosition,
        )

        val errNo = createTestFileSystem().use { fileSystem ->
            fileSystem.execute(WriteFd, request).fold(
                ifLeft = { it.errno },
                ifRight = { FileSystemErrno.SUCCESS },
            )
        }

        assertThat(errNo).isEqualTo(FileSystemErrno.BADF)
    }
}
