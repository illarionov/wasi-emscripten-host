/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.fallocate

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.FBIG
import at.released.weh.filesystem.model.Whence.CUR
import at.released.weh.filesystem.model.Whence.SET
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.seek.SeekFd
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.TEST_CONTENT
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.test.filesystem.assertions.fileSize
import kotlinx.io.buffered
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.fail

class FallocateTest : BaseFileSystemIntegrationTest() {
    @Test
    fun extending_a_file_should_preserve_its_contents_and_position() {
        val content = "a".repeat(100)
        val testFile = tempFolder.createTestFile(content = content)

        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile))
                .getOrElse { fail("Can not open test file") }

            fs.execute(SeekFd, SeekFd(fd, 50, SET)).onLeft { fail("Can not set new position") }

            fs.execute(FallocateFd, FallocateFd(fd, 90, 110)).onLeft { fail("Can not fallocate") }

            // Extending the file must leave the cursor at the selected offset.
            val position = fs.execute(SeekFd, SeekFd(fd, 0, CUR))
                .getOrElse { fail("Can not get current position") }

            assertThat(position).isEqualTo(50)
        }

        // Only the newly allocated part should read as zeros, including the final byte.
        assertThat(tempFolder.readFileContentToString()).isEqualTo(content + "\u0000".repeat(100))
    }

    @Test
    public fun fallocate_in_file_should_not_change_size_and_position() {
        val testFile = tempFolder.createTestFile(size = 100)

        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile))
                .getOrElse { fail("Can not open test file") }

            fs.execute(SeekFd, SeekFd(fd, 50, SET)).onLeft { fail("Can not set new position") }

            fs.execute(FallocateFd, FallocateFd(fd, 10, 80)).onLeft { fail("Can not fallocate") }

            val position = fs.execute(SeekFd, SeekFd(fd, 0, CUR))
                .getOrElse { fail("Can not get current position") }

            assertThat(position).isEqualTo(50)
        }

        assertThat(testFile).fileSize().isEqualTo(100)

        val oldContent: ByteArray = SystemFileSystem.source(testFile).buffered().use {
            it.readByteArray(100)
        }

        assertThat(oldContent.all { it == 0xdd.toByte() }).isTrue()
    }

    @Test
    public fun fallocate_outsize_file_should_change_size() {
        val testFile = tempFolder.createTestFile(size = 100)

        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile))
                .getOrElse { fail("Can not open test file") }
            fs.execute(FallocateFd, FallocateFd(fd, 199, 1)).onLeft { fail("Can not fallocate") }
        }

        assertThat(testFile).fileSize().isEqualTo(200)
    }

    @Test
    fun extending_a_read_only_file_should_fail_without_changing_its_contents() {
        val file = tempFolder.createTestFile()
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(file, O_RDONLY)).getOrElse { fail(it.message) }
            fs.execute(SeekFd, SeekFd(fd, 5, SET)).getOrElse { fail(it.message) }

            // Even a small extension requires write access to the file.
            val result = fs.execute(FallocateFd, FallocateFd(fd, 0, 20))
            assertThat(result.leftOrNull()?.errno).isEqualTo(BADF)

            // The failed extension must leave the cursor in place.
            val position = fs.execute(SeekFd, SeekFd(fd, 0, CUR)).getOrElse { fail(it.message) }
            assertThat(position).isEqualTo(5L)
        }
        assertThat(tempFolder.readFileContentToString()).isEqualTo(TEST_CONTENT)
    }

    @Test
    fun allocating_on_a_closed_descriptor_should_return_badf() {
        val file = tempFolder.createTestFile()
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(file)).getOrElse { fail(it.message) }
            fs.execute(CloseFd, CloseFd(fd)).getOrElse { fail(it.message) }

            val result = fs.execute(FallocateFd, FallocateFd(fd, 0, 20))
            assertThat(result.leftOrNull()?.errno).isEqualTo(BADF)
        }
        assertThat(tempFolder.readFileContentToString()).isEqualTo(TEST_CONTENT)
    }

    @Test
    fun fallocate_with_overflowing_end_preserves_file_and_position() {
        val testFile = tempFolder.createTestFile()
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile))
                .getOrElse { fail("Open failed: $it") }
            fs.execute(SeekFd, SeekFd(fd, 5, SET)).onLeft { fail("Initial seek failed: $it") }

            // Reject an unrepresentable allocation end before making any changes.
            val error = fs.execute(FallocateFd, FallocateFd(fd, Long.MAX_VALUE, 32)).leftOrNull()
            assertThat(error?.errno).isEqualTo(FBIG)

            val position = fs.execute(SeekFd, SeekFd(fd, 0, CUR))
                .getOrElse { fail("Can not get current position: $it") }
            assertThat(position).isEqualTo(5L)
        }

        assertThat(testFile).fileSize().isEqualTo(TEST_CONTENT.encodeToByteArray().size.toLong())
        assertThat(tempFolder.readFileContentToString()).isEqualTo(TEST_CONTENT)
    }
}
