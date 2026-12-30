/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isIn
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.FileSystemErrno.LOOP
import at.released.weh.filesystem.model.Filetype.DIRECTORY
import at.released.weh.filesystem.model.Filetype.UNKNOWN
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_NOFOLLOW
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.symlink.Symlink
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.assertHardlinkDenied
import at.released.weh.filesystem.testutil.assertNotCapable
import at.released.weh.filesystem.testutil.assertOpenDenied
import at.released.weh.filesystem.testutil.assertRenameDenied
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.restrictedFileSystem
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.createJunction
import at.released.weh.test.filesystem.assertions.isNotExists
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.JVM_ON_WINDOWS
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.MINGW
import at.released.weh.test.ignore.annotations.dynamic.isCurrentSystem
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.fail

class WindowsRestrictedPathTest : BaseFileSystemIntegrationTest() {
    @Test
    fun a_junction_should_allow_inspection_but_not_traversal() = withJunction { fs ->
        val link = "junction".toVirtualPath()
        val entry = fs.execute(Stat, Stat(link, followSymlinks = false)).getOrElse { fail(it.message) }
        if (JVM_ON_WINDOWS.isCurrentSystem()) {
            // Depending on the JDK, NIO reports a junction as a directory or an unknown file type.
            assertThat(entry.type).isIn(DIRECTORY, UNKNOWN)
        } else {
            assertThat(entry.type).isEqualTo(DIRECTORY)
        }

        // A trailing separator requires traversal even when the caller asks for the entry itself.
        fs.execute(Stat, Stat(link)).assertNotCapable()
        fs.execute(Stat, Stat("junction\\".toVirtualPath(), followSymlinks = false)).assertNotCapable()
        fs.assertOpenDenied("junction/file")
        fs.assertOpenDenied("junction\\file")
    }

    @Test
    fun opening_a_junction_without_following_should_not_return_a_directory_descriptor() = withJunction { fs ->
        val flags = O_RDONLY or O_NOFOLLOW
        val request = Open("junction".toVirtualPath(), tempFolderDirectoryFd, openFlags = flags, fdFlags = 0)
        assertThat(fs.execute(Open, request).leftOrNull()?.errno).isEqualTo(LOOP)
    }

    @Test
    fun renaming_a_directory_over_a_junction_should_not_inspect_its_target() = withJunction { fs ->
        fs.assertRenameDenied("directory", "junction")
    }

    @Test
    fun a_junction_should_not_be_used_as_the_parent_of_a_new_entry() = withJunction { fs ->
        val destination = "junction\\new"
        fs.assertHardlinkDenied("file", destination)
        fs.assertRenameDenied("file", destination)
        fs.execute(Symlink, Symlink("file".toVirtualPath(), destination.toVirtualPath())).assertNotCapable()

        // Failed operations must leave both directories unchanged.
        assertThat(tempFolder.path("outside/new")).isNotExists()
        assertThat(tempFolder.readFileContentToString("root/file")).isEqualTo("inside")
    }

    @Test
    fun mixed_separators_should_preserve_the_directory_boundary() = onWindows {
        restrictedFileSystem().use { fs ->
            listOf(
                "..\\outside/file",
                "outside-dir-link\\file",
                ".\\outside-dir-link/file",
            ).forEach(fs::assertOpenDenied)
            fs.assertHardlinkDenied("file", "outside-dir-link\\new")
        }
    }

    @Test
    fun the_parent_should_be_resolved_after_expanding_directory_links() = onWindows {
        restrictedFileSystem {
            createTestDirectory("root/nested/child")
            createTestSymlink("nested/child", "root/alias", SYMLINK_TO_DIRECTORY)
        }.use { fs ->
            val base = tempFolderDirectoryFd
            val destination = "alias\\../new".toVirtualPath()
            val request = Hardlink(base, "file".toVirtualPath(), base, destination, followSymlinks = false)
            fs.execute(Hardlink, request).getOrElse { fail(it.message) }
        }

        // The parent of alias is nested after expanding the link to nested/child.
        assertThat(tempFolder.readFileContentToString("root/nested/new")).isEqualTo("inside")
        assertThat(tempFolder.path("root/new")).isNotExists()
    }

    private fun withJunction(block: (FileSystem) -> Unit) = onWindows {
        val root = tempFolder.createTestDirectory("root")
        tempFolder.createTestDirectory("root/directory")
        val outside = tempFolder.createTestDirectory("outside")
        tempFolder.createTestFile("root/file", "inside")
        tempFolder.createTestFile("outside/file", "outside")

        // Create a real mount-point reparse tag before the host shares the directory.
        createJunction(target = outside, junction = Path(root, "junction")).use {
            createTestFileSystem(root).use(block)
        }
    }

    private fun onWindows(block: () -> Unit) {
        if (MINGW.isCurrentSystem() || JVM_ON_WINDOWS.isCurrentSystem()) {
            block()
        }
    }
}
