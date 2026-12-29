/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.unlinkfile

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.error.UnlinkError
import at.released.weh.filesystem.model.FileSystemErrno.ISDIR
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.fdattributes.FdAttributes
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.op.unlink.UnlinkFile
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isExists
import at.released.weh.test.filesystem.assertions.isNotExists
import kotlin.test.Test
import kotlin.test.fail

class UnlinkFileTest : BaseFileSystemIntegrationTest() {
    @Test
    fun unlinkfile_success_case() {
        val testFile = tempFolder.createTestFile(size = 100)
        createTestFileSystem().use { fs ->
            val request = UnlinkFile(testFile.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkFile, request).getOrElse { fail("UnlinkFile failed: $it") }
        }
        assertThat(testFile).isNotExists()
    }

    @Test
    fun open_descriptors_should_still_access_the_unlinked_file_after_name_reuse() {
        val file = tempFolder.createTestFile("file", "inside")
        val base = tempFolderDirectoryFd
        tempFolder.createTestFile("replacement", "new")

        createTestFileSystem().use { fs ->
            val writer = fs.execute(Open, Open.createForTestFile(file)).getOrElse { fail(it.message) }
            val reader = fs.execute(Open, Open.createForTestFile(file, O_RDONLY)).getOrElse { fail(it.message) }
            val name = file.name.toVirtualPath()
            fs.execute(UnlinkFile, UnlinkFile(name, base)).getOrElse { fail(it.message) }

            // The descriptor still reports the file type while the original name is absent.
            val attributes = fs.execute(FdAttributes, FdAttributes(reader)).getOrElse { fail(it.message) }
            assertThat(attributes.type).isEqualTo(Filetype.REGULAR_FILE)

            // Reusing the name must leave both descriptors attached to the original file.
            val replace = Rename(base, "replacement".toVirtualPath(), base, name)
            fs.execute(Rename, replace).getOrElse { fail(it.message) }
            val data = FileSystemByteBuffer("IN".encodeToByteArray())
            fs.execute(WriteFd, WriteFd(writer, listOf(data))).getOrElse { fail(it.message) }
            val bytes = ByteArray(6)
            fs.execute(ReadFd, ReadFd(reader, listOf(FileSystemByteBuffer(bytes)))).getOrElse { fail(it.message) }
            assertThat(bytes.decodeToString()).isEqualTo("INside")
            assertThat(tempFolder.readFileContentToString("file")).isEqualTo("new")
        }
    }

    @Test
    fun unlinkfile_on_directory_should_fail() {
        val testDirectory = tempFolder.createTestDirectory()
        val unlinkError: UnlinkError? = createTestFileSystem().use { fs ->
            val request = UnlinkFile(testDirectory.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkFile, request).leftOrNull()
        }
        assertThat(unlinkError?.errno).isEqualTo(ISDIR)
    }

    @Test
    fun unlinkfile_symlink_success_case() {
        val testFile = tempFolder.createTestFile(size = 100)
        val testSymlink = tempFolder.createTestSymlink(testFile.name, "testSymlink")

        createTestFileSystem().use { fs ->
            val request = UnlinkFile(testSymlink.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkFile, request).getOrElse { fail("UnlinkFile failed for symlink: $it") }
        }
        assertThat(testFile).isExists()
        assertThat(testSymlink).isNotExists()
    }

    @Test
    fun unlinkfile_on_symlink_to_directory_should_success() {
        val testSymlink = tempFolder.createTestSymlink("testDirectory", "testSymlink", SYMLINK_TO_DIRECTORY)

        createTestFileSystem().use { fs ->
            val request = UnlinkFile(testSymlink.name.toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(UnlinkFile, request).getOrElse { fail("UnlinkFile failed for symlink: $it") }
        }
        assertThat(testSymlink).isNotExists()
    }
}
