/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.settimestamp

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.tableOf
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_ATIME_NS
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_MTIME_NS
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.op.stat.timeNanos
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_FILE
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.restrictedFileSystem
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.ignore.annotations.IgnoreJvm
import kotlin.test.Test
import kotlin.test.fail

class SetTimestampTest : BaseFileSystemIntegrationTest() {
    @Test
    fun set_timestamp_change_atime_mtime_on_file_or_directory_success_case() {
        tableOf("isDirectory", "fileName", "testAtime", "testMtime")
            .row<Boolean, String, Long?, Long?>(false, "f1", TEST_ATIME_NS, TEST_MTIME_NS)
            .row(false, "f2", null, TEST_MTIME_NS)
            .row(false, "f3", TEST_ATIME_NS, null)
            .row(false, "f4", null, null)
            .row(true, "d1", TEST_ATIME_NS, TEST_MTIME_NS)
            .row(true, "d2", null, TEST_MTIME_NS)
            .row(true, "d3", TEST_ATIME_NS, null)
            .row(true, "d4", null, null)
            .forAll { isDirectory, fileName, testAtime, testMtime ->
                val testFile = if (isDirectory) {
                    tempFolder.createTestDirectory(fileName)
                } else {
                    tempFolder.createTestFile(fileName)
                }

                val path = testFile.name.toVirtualPath()
                val (oldStat, newStat) = createTestFileSystem().use { fs ->
                    val oldStat = fs.getFileStat(path)

                    val request = SetTimestamp(
                        path = path,
                        baseDirectory = tempFolderDirectoryFd,
                        atimeNanoseconds = testAtime,
                        mtimeNanoseconds = testMtime,
                        followSymlinks = true,
                    )

                    fs.execute(SetTimestamp, request).onLeft { fail("Can not set timestamp") }

                    val newStat = fs.getFileStat(path)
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
    fun setting_link_timestamp_without_following_preserves_the_target() {
        restrictedFileSystem {
            createTestSymlink("file", "root/alias", SYMLINK_TO_FILE)
        }.use { fs ->
            val link = "./alias".toVirtualPath()
            val file = "file".toVirtualPath()
            val before = fs.getFileStat(file)
            val update = SetTimestamp(
                link,
                atimeNanoseconds = null,
                mtimeNanoseconds = TEST_MTIME_NS,
                followSymlinks = false,
            )
            fs.execute(SetTimestamp, update).getOrElse { fail(it.message) }

            // Only the link's modification time should change.
            val linkStat = fs.getFileStat(link, followSymlinks = false)
            assertThat(linkStat.modificationTime.timeNanos).isEqualTo(TEST_MTIME_NS)
            assertThat(fs.getFileStat(file).modificationTime).isEqualTo(before.modificationTime)
        }
    }

    @Test
    @IgnoreJvm // NIO setTimes(null, null, null) succeeds even when the file is missing.
    fun omitting_both_timestamps_still_checks_for_a_missing_file() {
        createTestFileSystem().use { fs ->
            val update = SetTimestamp(
                "missing".toVirtualPath(),
                atimeNanoseconds = null,
                mtimeNanoseconds = null,
                followSymlinks = false,
            )

            // The path must exist even when neither timestamp changes.
            assertThat(fs.execute(SetTimestamp, update).leftOrNull()?.errno).isEqualTo(NOENT)
        }
    }

    private fun FileSystem.getFileStat(path: VirtualPath, followSymlinks: Boolean = true): StructStat =
        execute(Stat, Stat(path, tempFolderDirectoryFd, followSymlinks)).getOrElse { fail(it.message) }
}
