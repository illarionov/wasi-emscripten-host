/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.unlinkdirectory

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isIn
import at.released.weh.filesystem.error.UnlinkError
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.model.FileSystemErrno.NOTDIR
import at.released.weh.filesystem.model.FileSystemErrno.NOTEMPTY
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.stat.StatFd
import at.released.weh.filesystem.op.unlink.UnlinkDirectory
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_FILE
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.op.createForTestDirectory
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isExists
import at.released.weh.test.filesystem.assertions.isNotExists
import kotlin.test.Test
import kotlin.test.fail

class UnlinkDirectoryTest : BaseFileSystemIntegrationTest() {
    @Test
    fun unlinkdirectory_success_case() {
        val testFile = tempFolder.createTestDirectory()
        createTestFileSystem().use { fs ->
            val request = UnlinkDirectory(testFile.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkDirectory, request).getOrElse { fail("UnlinkDirectory failed: $it") }
        }
        assertThat(testFile).isNotExists()
    }

    @Test
    fun unlinkdirectory_on_file_should_fail() {
        val testDirectory = tempFolder.createTestFile()
        val unlinkError: UnlinkError? = createTestFileSystem().use { fs ->
            val request = UnlinkDirectory(testDirectory.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkDirectory, request).leftOrNull()
        }
        assertThat(unlinkError?.errno).isEqualTo(NOTDIR)
    }

    @Test
    fun unlinkdirectory_on_nonexistent_path_should_fail() {
        val unlinkError: UnlinkError? = createTestFileSystem().use { fs ->
            val request = UnlinkDirectory("nonexistent".toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkDirectory, request).leftOrNull()
        }
        assertThat(unlinkError?.errno).isIn(NOENT, NOTDIR)
    }

    @Test
    fun unlinkdirectory_on_symlink_to_directory_should_fail() {
        val testDirectory = tempFolder.createTestDirectory()
        val testSymlink = tempFolder.createTestSymlink(testDirectory.name, "testSymlink", SYMLINK_TO_DIRECTORY)

        createTestFileSystem().use { fs ->
            for (name in listOf(testSymlink.name, "${testSymlink.name}/")) {
                val request = UnlinkDirectory(name.toVirtualPath(), tempFolderDirectoryFd)
                val error = fs.execute(UnlinkDirectory, request).leftOrNull()
                // Removing a directory entry must never follow the link to its target.
                assertThat(error?.errno, name = "UnlinkDirectory($name)").isIn(NOENT, NOTDIR)
            }
        }

        assertThat(testDirectory).isExists()
        assertThat(testSymlink).isExists()
    }

    @Test
    fun unlinkdirectory_on_symlink_to_file_should_fail() {
        val testFile = tempFolder.createTestFile()
        val testSymlink = tempFolder.createTestSymlink(testFile.name, "testSymlink", SYMLINK_TO_FILE)

        val unlinkError: UnlinkError? = createTestFileSystem().use { fs ->
            val request = UnlinkDirectory(testSymlink.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkDirectory, request).leftOrNull()
        }
        assertThat(unlinkError?.errno).isEqualTo(NOTDIR)
        assertThat(testFile).isExists()
        assertThat(testSymlink).isExists()
    }

    @Test
    fun unlinkdirectory_on_symlink_to_nonexistent_target_should_fail() {
        val testSymlink = tempFolder.createTestSymlink("nonexistent_target", "testSymlink", SYMLINK_TO_DIRECTORY)

        val unlinkError: UnlinkError? = createTestFileSystem().use { fs ->
            val request = UnlinkDirectory(testSymlink.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkDirectory, request).leftOrNull()
        }
        assertThat(unlinkError?.errno).isEqualTo(NOTDIR)
    }

    @Test
    fun failed_directory_removal_should_keep_the_descriptor_usable() {
        val dir = tempFolder.createTestDirectory("dir")
        tempFolder.createTestFile("dir/child", "inside")

        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestDirectory(dir)).getOrElse { fail(it.message) }
            val request = UnlinkDirectory(dir.name.toVirtualPath(), tempFolderDirectoryFd)
            val remove = fs.execute(UnlinkDirectory, request)

            // The directory is not empty. Its descriptor still opens the original child.
            assertThat(remove.leftOrNull()?.errno).isEqualTo(NOTEMPTY)

            val open = Open("child".toVirtualPath(), DirectoryFd(fd), O_RDONLY, 0)
            val child = fs.execute(Open, open).getOrElse { fail(it.message) }
            assertThat(fs.execute(StatFd, StatFd(child)).getOrElse { fail(it.message) }.size).isEqualTo(6L)
        }
    }

    @Test
    fun unlinkdirectory_on_not_empty_directory_should_fail() {
        tempFolder.createTestDirectory("testdir")
        tempFolder.createTestFile("testdir/testfile.txt", size = 100)

        val unlinkError: UnlinkError? = createTestFileSystem().use { fs ->
            val request = UnlinkDirectory("testdir".toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkDirectory, request).leftOrNull()
        }
        assertThat(unlinkError?.errno).isEqualTo(NOTEMPTY)
    }
}
