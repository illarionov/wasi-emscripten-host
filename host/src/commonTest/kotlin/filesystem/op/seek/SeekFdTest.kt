/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.seek

import arrow.core.getOrElse
import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.tableOf
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.model.FileSystemErrno.INVAL
import at.released.weh.filesystem.model.Whence.CUR
import at.released.weh.filesystem.model.Whence.END
import at.released.weh.filesystem.model.Whence.SET
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.test.filesystem.assertions.fileSize
import kotlin.test.Test
import kotlin.test.fail

internal expect val expectedSeekOverflowErrno: FileSystemErrno

private const val TWO_GIB = 1L shl 31

class SeekFdTest : BaseFileSystemIntegrationTest() {
    @Test
    fun seek_should_accept_offsets_around_two_gibibytes() {
        val testFile = tempFolder.createTestFile(size = 100)
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile, O_RDONLY)).getOrElse { fail(it.message) }

            tableOf("start", "whence", "offset", "expectedPosition")
                .row(0L, SET, TWO_GIB - 1, TWO_GIB - 1)
                .row(0L, SET, TWO_GIB, TWO_GIB)
                .row(0L, SET, TWO_GIB + 1, TWO_GIB + 1)
                .row(10L, CUR, TWO_GIB, TWO_GIB + 10)
                .row(TWO_GIB + 1, CUR, -(TWO_GIB + 1), 0L)
                .row(0L, END, TWO_GIB, TWO_GIB + 100)
                .forAll { start, whence, offset, expectedPosition ->
                    fs.execute(SeekFd, SeekFd(fd, start, SET)).getOrElse { fail(it.message) }

                    // Both fd_seek and fd_tell must report the full 64-bit position.
                    assertThat(fs.execute(SeekFd, SeekFd(fd, offset, whence))).isEqualTo(expectedPosition.right())
                    assertThat(fs.execute(SeekFd, SeekFd(fd, 0, CUR))).isEqualTo(expectedPosition.right())
                }
        }

        // Seeking beyond EOF must not extend the file.
        assertThat(testFile).fileSize().isEqualTo(100L)
    }

    @Test
    fun seek_from_end_adds_the_signed_offset() {
        val testFile = tempFolder.createTestFile(size = 100)
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile, O_RDONLY))
                .getOrElse { fail("Open failed: $it") }

            tableOf("offset", "expectedPosition")
                .row(-4L, 96L)
                .row(0L, 100L)
                .row(4L, 104L)
                .forAll { offset, expectedPosition ->
                    // Both seek and tell report the new position.
                    assertThat(fs.execute(SeekFd, SeekFd(fd, offset, END))).isEqualTo(expectedPosition.right())
                    assertThat(fs.execute(SeekFd, SeekFd(fd, 0, CUR))).isEqualTo(expectedPosition.right())
                }
        }

        // Seeking past EOF leaves the file size intact.
        assertThat(testFile).fileSize().isEqualTo(100L)
    }

    @Test
    fun seeking_before_the_start_preserves_the_current_position() {
        val testFile = tempFolder.createTestFile(size = 100)
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile, O_RDONLY))
                .getOrElse { fail("Open failed: $it") }
            fs.execute(SeekFd, SeekFd(fd, 10, SET)).getOrElse { fail("Initial seek failed: $it") }

            // A seek before the start of the file leaves the cursor at its original position.
            val error = fs.execute(SeekFd, SeekFd(fd, Long.MIN_VALUE, END)).leftOrNull()
            assertThat(error?.errno).isEqualTo(INVAL)
            assertThat(fs.execute(SeekFd, SeekFd(fd, 0, CUR))).isEqualTo(10L.right())
        }
    }

    @Test
    fun relative_seek_overflow_preserves_the_current_position() {
        val testFile = tempFolder.createTestFile(size = 100)
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile, O_RDONLY))
                .getOrElse { fail("Open failed: $it") }
            fs.execute(SeekFd, SeekFd(fd, 10, SET)).getOrElse { fail("Initial seek failed: $it") }

            // Each backend reports its overflow error without moving the cursor.
            for (whence in listOf(END, CUR)) {
                val error = fs.execute(SeekFd, SeekFd(fd, Long.MAX_VALUE, whence)).leftOrNull()
                assertThat(error?.errno, name = "$whence errno").isEqualTo(expectedSeekOverflowErrno)
                assertThat(fs.execute(SeekFd, SeekFd(fd, 0, CUR)), name = "$whence position").isEqualTo(10L.right())
            }
        }
    }
}
