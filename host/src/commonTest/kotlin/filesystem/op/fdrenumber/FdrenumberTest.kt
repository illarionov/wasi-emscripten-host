/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.fdrenumber

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDWR
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.TEST_CONTENT
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.filesystem.testutil.readFileContentToString
import kotlin.test.Test
import kotlin.test.fail

class FdrenumberTest : BaseFileSystemIntegrationTest() {
    @Test
    fun self_renumber_keeps_the_descriptor_open_and_rejects_it_after_close() {
        val testFile = tempFolder.createTestFile(content = "")
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(testFile, O_RDWR))
                .getOrElse { fail("Open failed: $it") }

            // Renumber the descriptor to itself.
            fs.execute(Fdrenumber, Fdrenumber(fd, fd)).getOrElse { fail("Fdrenumber failed: $it") }

            // The same descriptor still accepts writes.
            val content = TEST_CONTENT.encodeToByteArray()
            val write = WriteFd(fd, listOf(FileSystemByteBuffer(content)))
            val bytesWritten = fs.execute(WriteFd, write).getOrElse { fail("WriteFd failed: $it") }
            assertThat(bytesWritten).isEqualTo(content.size.toULong())

            fs.execute(CloseFd, CloseFd(fd)).getOrElse { fail("CloseFd failed: $it") }

            // Renumbering the closed descriptor returns BADF.
            val error = fs.execute(Fdrenumber, Fdrenumber(fd, fd)).leftOrNull()
            assertThat(error?.errno).isEqualTo(FileSystemErrno.BADF)
        }

        // The file retains the written content after close.
        assertThat(tempFolder.readFileContentToString()).isEqualTo(TEST_CONTENT)
    }
}
