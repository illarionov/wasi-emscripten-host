/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.settimestamp

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import assertk.tableOf
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_ATIME_NS
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_MTIME_NS
import at.released.weh.filesystem.op.stat.StatFd
import at.released.weh.filesystem.op.stat.timeNanos
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestDirectory
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import kotlin.test.Test
import kotlin.test.fail

class SetTimestampFdTest : BaseFileSystemIntegrationTest() {
    @Test
    fun set_timestampfd_change_atime_mtime_on_file_success_case() {
        tableOf("fileName", "testAtime", "testMtime")
            .row<String, Long?, Long?>("t1", TEST_ATIME_NS, TEST_MTIME_NS)
            .row("t2", null, TEST_MTIME_NS)
            .row("t3", TEST_ATIME_NS, null)
            .row("t4", null, null)
            .forAll { fileName, testAtime, testMtime ->
                val testFile = tempFolder.createTestFile(fileName)
                val (oldStat, newStat) = createTestFileSystem().use { fs ->
                    val fd = fs.execute(Open, Open.createForTestFile(testFile))
                        .getOrElse { fail("Can not open test file") }

                    val oldStat = fs.execute(StatFd, StatFd(fd)).getOrElse { fail("Can not get stat") }

                    fs.execute(SetTimestampFd, SetTimestampFd(fd, testAtime, testMtime))
                        .onLeft { fail("Can not set timestamp") }

                    val newStat = fs.execute(StatFd, StatFd(fd)).getOrElse { fail("Can not get stat") }

                    oldStat to newStat
                }

                if (testAtime != null) {
                    assertThat(newStat.accessTime.timeNanos).isEqualTo(testAtime)
                } else {
                    assertThat(newStat.accessTime).isEqualTo(oldStat.accessTime)
                }
                if (testMtime != null) {
                    assertThat(newStat.modificationTime.timeNanos).isEqualTo(testMtime)
                    // The guest supplies mtime. The file system tracks status changes independently.
                    assertThat(newStat.changeStatusTime.timeNanos).isNotEqualTo(testMtime)
                } else {
                    assertThat(newStat.modificationTime).isEqualTo(oldStat.modificationTime)
                }
            }
    }

    @Test
    fun set_timestampfd_change_atime_mtime_on_directory_success_case() {
        tableOf("directoryName", "testAtime", "testMtime")
            .row<String, Long?, Long?>("d1", TEST_ATIME_NS, TEST_MTIME_NS)
            .row("d2", null, TEST_MTIME_NS)
            .row("d3", TEST_ATIME_NS, null)
            .row("d4", null, null)
            .forAll { fileName, testAtime, testMtime ->
                val testDirectory = tempFolder.createTestDirectory(fileName)
                val (oldStat, newStat) = createTestFileSystem().use { fs ->
                    val fd = fs.execute(Open, Open.createForTestDirectory(testDirectory))
                        .getOrElse { fail("Can not open test directory") }

                    val oldStat = fs.execute(StatFd, StatFd(fd)).getOrElse { fail("Can not get stat") }

                    fs.execute(SetTimestampFd, SetTimestampFd(fd, testAtime, testMtime))
                        .onLeft { fail("Can not set timestamp") }

                    val newStat = fs.execute(StatFd, StatFd(fd)).getOrElse { fail("Can not get stat") }

                    oldStat to newStat
                }

                if (testAtime != null) {
                    assertThat(newStat.accessTime.timeNanos).isEqualTo(testAtime)
                } else {
                    assertThat(newStat.accessTime).isEqualTo(oldStat.accessTime)
                }
                if (testMtime != null) {
                    assertThat(newStat.modificationTime.timeNanos).isEqualTo(testMtime)
                } else {
                    assertThat(newStat.modificationTime).isEqualTo(oldStat.modificationTime)
                }
            }
    }

    @Test
    fun setting_only_atime_should_allow_later_writes_to_update_mtime() {
        val file = tempFolder.createTestFile(content = "")
        val open = Open.createForTestFile(file)
        createTestFileSystem().use { fs ->
            // Set a distinct mtime before opening the handle used for the write.
            val initial = SetTimestamp(file.name.toVirtualPath(), tempFolderDirectoryFd, null, TEST_MTIME_NS, true)
            fs.execute(SetTimestamp, initial).getOrElse { fail(it.message) }
            val fd = fs.execute(Open, open).getOrElse { fail(it.message) }
            fs.execute(SetTimestampFd, SetTimestampFd(fd, TEST_ATIME_NS, null)).getOrElse { fail(it.message) }

            // Setting atime alone preserves the previous mtime.
            val before = fs.execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }
            assertThat(before.modificationTime.timeNanos).isEqualTo(TEST_MTIME_NS)

            val write = WriteFd(fd, listOf(FileSystemByteBuffer(byteArrayOf(1))))
            fs.execute(WriteFd, write).getOrElse { fail(it.message) }
            fs.execute(CloseFd, CloseFd(fd)).getOrElse { fail(it.message) }

            // Windows can defer the mtime update until the writer closes the file.
            val reopened = fs.execute(Open, open).getOrElse { fail(it.message) }
            val after = fs.execute(StatFd, StatFd(reopened)).getOrElse { fail(it.message) }
            assertThat(after.modificationTime.timeNanos).isNotEqualTo(TEST_MTIME_NS)
        }
    }
}
