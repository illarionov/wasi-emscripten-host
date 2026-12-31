/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.unlink

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.op.chmod.ChmodFd
import at.released.weh.filesystem.op.chown.ChownFd
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_CREAT
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_DIRECTORY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDWR
import at.released.weh.filesystem.op.readdir.ReadDirFd
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.op.settimestamp.SetTimestampFd
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_MTIME_NS
import at.released.weh.filesystem.op.stat.StatFd
import at.released.weh.filesystem.op.stat.timeNanos
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import kotlin.test.Test
import kotlin.test.fail

class JvmUnlinkTest : BaseFileSystemIntegrationTest() {
    private val base = tempFolderDirectoryFd

    @Test
    fun reusing_a_file_name_should_not_redirect_metadata_operations() {
        tempFolder.createTestFile("file", "inside")

        createTestFileSystem().use { fs ->
            val first = fs.open("file")
            val second = fs.open("file")
            fs.execute(UnlinkFile, UnlinkFile("file".toVirtualPath(), base)).getOrElse { fail(it.message) }
            val replacement = fs.open("file", O_CREAT or O_RDWR)
            val originalTime = fs.modificationTime(replacement)

            // Neither descriptor can use the replacement's path to read or change metadata.
            for (fd in listOf(first, second)) {
                val update = fs.execute(SetTimestampFd, SetTimestampFd(fd, null, TEST_MTIME_NS))
                assertThat(update.leftOrNull()?.errno).isEqualTo(NOENT)
                assertThat(fs.execute(StatFd, StatFd(fd)).leftOrNull()?.errno).isEqualTo(NOENT)
            }
            assertThat(fs.execute(ChmodFd, ChmodFd(first, 0)).leftOrNull()?.errno).isEqualTo(NOENT)
            assertThat(fs.execute(ChownFd, ChownFd(second, -1, -1)).leftOrNull()?.errno).isEqualTo(NOENT)
            assertThat(fs.modificationTime(replacement)).isEqualTo(originalTime)
        }
    }

    @Test
    fun unlinking_a_file_should_discard_its_cached_directory_entry() {
        tempFolder.createTestFile("child")
        createTestFileSystem().use { fs ->
            val entries = fs.execute(ReadDirFd, ReadDirFd(base.fd)).getOrElse { fail(it.message) }
                .use { it.take(3).toList() }
            assertThat(entries.last().name).isEqualTo("child")
            fs.execute(UnlinkFile, UnlinkFile("child".toVirtualPath(), base)).getOrElse { fail(it.message) }

            // Retry from the last complete entry, immediately before the removed file.
            val request = ReadDirFd(base.fd, Cookie(entries[1].cookie))
            val resumed = fs.execute(ReadDirFd, request).getOrElse { fail(it.message) }
            assertThat(resumed.use { it.toList() }).isEmpty()
        }
    }

    @Test
    fun removed_directory_descriptor_should_not_access_the_replacement_directory() {
        tempFolder.createTestDirectory("dir")
        tempFolder.createTestDirectory("replacement")
        tempFolder.createTestFile("replacement/child")

        createTestFileSystem().use { fs ->
            val fd = fs.open("dir", O_DIRECTORY)
            fs.execute(UnlinkDirectory, UnlinkDirectory("dir".toVirtualPath(), base)).getOrElse { fail(it.message) }
            val replace = Rename(base, "replacement".toVirtualPath(), base, "dir".toVirtualPath())
            fs.execute(Rename, replace).getOrElse { fail(it.message) }

            // The old descriptor can neither enumerate the new directory nor open its children.
            val open = Open("child".toVirtualPath(), DirectoryFd(fd), O_RDONLY, 0)
            assertThat(fs.execute(Open, open).leftOrNull()?.errno).isEqualTo(NOENT)
            assertThat(fs.execute(ReadDirFd, ReadDirFd(fd)).leftOrNull()?.errno).isEqualTo(NOENT)
        }
    }

    private fun FileSystem.open(name: String, flags: Int = O_RDONLY): Int =
        execute(Open, Open(name.toVirtualPath(), base, flags, 0)).getOrElse { fail(it.message) }

    private fun FileSystem.modificationTime(fd: Int): Long =
        execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }.modificationTime.timeNanos
}
