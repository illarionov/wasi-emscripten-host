/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.symlink

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FileSystemErrno.EXIST
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.TEST_CONTENT
import at.released.weh.filesystem.testutil.TEST_FILE_NAME
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import kotlin.test.Test
import kotlin.test.fail

class SymlinkTest : BaseFileSystemIntegrationTest() {
    @Test
    fun a_nested_symlink_should_resolve_its_directory_target_relative_to_its_parent() {
        with(tempFolder) {
            createTestFile("target", "file at the root")
            createTestDirectory("subdir/target")
            createTestFile("subdir/target/file", TEST_CONTENT)
        }
        createTestFileSystem().use { fs ->
            val request = Symlink("target".toVirtualPath(), "subdir/link".toVirtualPath(), tempFolderDirectoryFd)
            fs.execute(Symlink, request).getOrElse { fail(it.message) }
        }

        // The host must traverse the link to subdir/target despite the file named target at the root.
        assertThat(tempFolder.readFileContentToString("subdir/link/file")).isEqualTo(TEST_CONTENT)
    }

    @Test
    fun a_nested_symlink_should_preserve_parent_components_in_its_target() {
        with(tempFolder) {
            createTestDirectory("subdir")
            createTestDirectory("target")
            createTestFile("target/file", TEST_CONTENT)
        }
        val target = "../target".toVirtualPath()
        val link = "subdir/link".toVirtualPath()
        createTestFileSystem().use { fs ->
            val base = tempFolderDirectoryFd
            fs.execute(Symlink, Symlink(target, link, base)).getOrElse { fail(it.message) }

            // Looking up the target to determine its type must preserve the path stored in the link.
            val stored = fs.execute(ReadLink, ReadLink(link, base)).getOrElse { fail(it.message) }
            assertThat(stored).isEqualTo(target)
        }

        // The link leads to the directory one level above subdir.
        assertThat(tempFolder.readFileContentToString("subdir/link/file")).isEqualTo(TEST_CONTENT)
    }

    @Test
    fun symlink_should_preserve_an_existing_destination() {
        tempFolder.createTestFile("existing", "original")
        createTestFileSystem().use { fs ->
            val request = Symlink("missing".toVirtualPath(), "existing".toVirtualPath(), tempFolderDirectoryFd)
            assertThat(fs.execute(Symlink, request).leftOrNull()?.errno).isEqualTo(EXIST)
        }

        // A failed link creation must leave the existing entry untouched.
        assertThat(tempFolder.readFileContentToString("existing")).isEqualTo("original")
    }

    @Test
    public fun symlink_success_case() {
        tempFolder.createTestFile(TEST_FILE_NAME, TEST_CONTENT)

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Symlink,
                Symlink(
                    TEST_FILE_NAME.toVirtualPath(),
                    "newfile.txt".toVirtualPath(),
                    newPathBaseDirectory = tempFolderDirectoryFd,
                ),
            ).onLeft { error("Can not create symlink: $it") }
        }

        val newFileContent = tempFolder.readFileContentToString("newfile.txt")

        assertThat(newFileContent).isEqualTo(TEST_CONTENT)
    }

    @Test
    fun symlink_into_subdirectory_success_case() {
        tempFolder.createTestDirectory("subdir")
        tempFolder.createTestFile("subdir/testfile", TEST_CONTENT)

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Symlink,
                Symlink(
                    "subdir/testfile".toVirtualPath(),
                    "newfile.txt".toVirtualPath(),
                    newPathBaseDirectory = tempFolderDirectoryFd,
                ),
            ).onLeft { error("Can not create symlink: $it") }
        }

        val newFileContent = tempFolder.readFileContentToString("newfile.txt")

        assertThat(newFileContent).isEqualTo(TEST_CONTENT)
    }
}
