/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.common

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FileModeFlag.S_IRWXU
import at.released.weh.filesystem.model.Filetype.DIRECTORY
import at.released.weh.filesystem.op.checkaccess.CheckAccess
import at.released.weh.filesystem.op.chmod.Chmod
import at.released.weh.filesystem.op.chown.Chown
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.mkdir.Mkdir
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_DIRECTORY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_NOFOLLOW
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.op.settimestamp.SetTimestamp
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.symlink.Symlink
import at.released.weh.filesystem.op.unlink.UnlinkDirectory
import at.released.weh.filesystem.op.unlink.UnlinkFile
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_FILE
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
import at.released.weh.test.filesystem.assertions.isDirectory
import at.released.weh.test.filesystem.assertions.isNotExists
import at.released.weh.test.ignore.annotations.IgnoreMingw
import kotlin.test.Test
import kotlin.test.fail

class PathTraversalTest : BaseFileSystemIntegrationTest() {
    @Test
    fun relative_path_should_not_escape_sandbox() {
        restrictedFileSystem {
            createTestDirectory("root/sub")
        }.use {
            it.assertOpenDenied("sub/../../outside/file")
        }
    }

    @Test
    fun symlink_to_file_should_not_escape_sandbox() {
        restrictedFileSystem {
            createTestDirectory("root/sub")
            createTestSymlink(
                oldPath = "../../outside/file",
                newPath = "root/sub/outside-file-link",
                type = SYMLINK_TO_FILE,
            )
        }.use {
            it.assertOpenDenied("sub/outside-file-link")
        }
    }

    @Test
    fun symlink_to_directory_should_not_escape_sandbox() {
        // Following the directory symlink would open ../outside/file from the guest root.
        restrictedFileSystem().use { it.assertOpenDenied("outside-dir-link/file") }
    }

    @Test
    fun symlink_to_middle_directory_should_not_escape_sandbox() {
        restrictedFileSystem {
            createTestDirectory("outside/dir")
            createTestFile(testfilePath = "outside/dir/file", content = "outside")
            createTestDirectory("root/sub")
            createTestSymlink("../../outside", "root/sub/outside-dir-link", SYMLINK_TO_DIRECTORY)
        }.use {
            it.assertOpenDenied("sub/outside-dir-link/dir/file")
        }
    }

    @Test
    fun metadata_and_open_stay_beneath_the_base_directory() {
        restrictedFileSystem().use { fs ->
            // Reject the escape before checking the type or existence of the final component.
            listOf(
                "..",
                "./..",
                "../outside/file",
                "outside-dir-link/file",
                "outside-dir-link/missing",
                "/outside/file",
            )
                .map(String::toVirtualPath)
                .forEach { path ->
                    fs.execute(Open, Open(path, openFlags = O_DIRECTORY, fdFlags = 0)).assertNotCapable()
                    fs.execute(Stat, Stat(path, followSymlinks = false)).assertNotCapable()
                }

            fs.execute(Stat, Stat("..".toVirtualPath())).assertNotCapable()
        }
    }

    @Test
    fun following_a_link_outside_the_root_is_forbidden() {
        restrictedFileSystem().use { fs ->
            val link = "outside-dir-link".toVirtualPath()
            fs.execute(Stat, Stat(link)).assertNotCapable()
            fs.execute(CheckAccess, CheckAccess(link, mode = emptySet())).assertNotCapable()
        }
    }

    @Test
    @IgnoreMingw // WindowsChmod and WindowsChown return NOTSUP.
    fun chmod_and_chown_reject_a_link_outside_the_root() {
        restrictedFileSystem().use { fs ->
            val link = "outside-dir-link".toVirtualPath()
            fs.execute(Chmod, Chmod(link, mode = S_IRWXU)).assertNotCapable()
            fs.execute(Chown, Chown(link, owner = -1, group = -1)).assertNotCapable()
        }
    }

    @Test
    fun setting_timestamps_rejects_a_link_outside_the_root() {
        restrictedFileSystem().use { fs ->
            val update = SetTimestamp(
                "outside-dir-link".toVirtualPath(),
                atimeNanoseconds = null,
                mtimeNanoseconds = 0,
                followSymlinks = true,
            )
            fs.execute(SetTimestamp, update).assertNotCapable()
        }
    }

    @Test
    @IgnoreMingw // Windows still skips the final symlink check with a trailing slash.
    fun trailing_slash_must_not_bypass_the_root_boundary() {
        restrictedFileSystem {
            createTestDirectory("root/dir")
            createTestSymlink("dir", "root/inside-dir-link", SYMLINK_TO_DIRECTORY)
            createTestSymlink("outside-dir-link", "root/indirect", SYMLINK_TO_DIRECTORY)
        }.use { fs ->
            // A link inside the root resolves to its directory when followed by '/'.
            val inside = Stat("inside-dir-link/".toVirtualPath(), followSymlinks = false)
            assertThat(fs.execute(Stat, inside).getOrElse { fail(it.message) }.type).isEqualTo(DIRECTORY)

            // A trailing slash requires traversal of every link in the chain, even with no-follow flags.
            listOf(
                "outside-dir-link/",
                "indirect//",
                "indirect/./",
            ).forEach { name ->
                val path = name.toVirtualPath()
                fs.execute(Stat, Stat(path, followSymlinks = false)).assertNotCapable()
                fs.execute(Open, Open(path, openFlags = O_NOFOLLOW, fdFlags = 0)).assertNotCapable()
                fs.assertHardlinkDenied(name, "new")
            }
        }
    }

    @Test
    fun directory_entry_changes_reject_an_outside_parent() {
        restrictedFileSystem().use { fs ->
            val newPath = "outside-dir-link/new".toVirtualPath()
            val file = "outside-dir-link/file".toVirtualPath()
            fs.execute(Mkdir, Mkdir(newPath, mode = S_IRWXU)).assertNotCapable()
            fs.execute(ReadLink, ReadLink(file)).assertNotCapable()
            fs.execute(UnlinkFile, UnlinkFile(file)).assertNotCapable()
            fs.execute(UnlinkDirectory, UnlinkDirectory("outside-dir-link/empty".toVirtualPath())).assertNotCapable()
        }

        // The sibling directory must remain intact.
        with(tempFolder) {
            assertThat(path("outside/new")).isNotExists()
            assertThat(path("outside/empty")).isDirectory()
            assertThat(readFileContentToString("outside/file")).isEqualTo("outside")
        }
    }

    @Test
    @IgnoreMingw // WindowsSymlink validates the destination lexically without resolving its parent link.
    fun symlink_rejects_an_outside_parent() {
        restrictedFileSystem().use { fs ->
            val newPath = "outside-dir-link/new".toVirtualPath()
            fs.execute(Symlink, Symlink("file".toVirtualPath(), newPath)).assertNotCapable()
        }
        assertThat(tempFolder.path("outside/new")).isNotExists()
    }

    @Test
    fun rename_checks_both_endpoints() {
        restrictedFileSystem().use { fs ->
            fs.assertRenameDenied("outside-dir-link/file", "new")
            fs.assertRenameDenied("file", "outside-dir-link/new")
        }

        // Neither source may be moved and neither destination may be created.
        with(tempFolder) {
            assertThat(readFileContentToString("root/file")).isEqualTo("inside")
            assertThat(readFileContentToString("outside/file")).isEqualTo("outside")
            assertThat(path("root/new")).isNotExists()
            assertThat(path("outside/new")).isNotExists()
        }
    }

    @Test
    fun hardlink_rejects_an_outside_source() {
        restrictedFileSystem {
            createTestSymlink("../outside/file", "root/outside-file-link", SYMLINK_TO_FILE)
        }.use { fs ->
            fs.assertHardlinkDenied("outside-dir-link/file", "new")

            // Following a final symlink must enforce the same boundary as resolving its parent.
            fs.assertHardlinkDenied("outside-file-link", "new", followSymlinks = true)
        }
        assertThat(tempFolder.path("root/new")).isNotExists()
    }

    @Test
    @IgnoreMingw // WindowsHardlink validates the destination lexically without resolving its parent link.
    fun hardlink_rejects_an_outside_destination() {
        restrictedFileSystem {
            createTestSymlink("file", "root/inside-file-link", SYMLINK_TO_FILE)
        }.use { fs ->
            // Resolving a valid source must still leave the destination confined to its own base.
            fs.assertHardlinkDenied("file", "outside-dir-link/new")
            fs.assertHardlinkDenied("inside-file-link", "outside-dir-link/new", followSymlinks = true)
        }
        assertThat(tempFolder.path("outside/new")).isNotExists()
    }

    @Test
    fun opened_subdirectory_is_its_own_boundary() {
        restrictedFileSystem {
            createTestDirectory("root/sub")
        }.use { fs ->
            val open = Open("sub".toVirtualPath(), openFlags = O_DIRECTORY, fdFlags = 0)
            val sub = DirectoryFd(fs.execute(Open, open).getOrElse { fail(it.message) })

            // The file is inside the preopen but outside the directory passed to each operation.
            val sibling = "../file".toVirtualPath()
            fs.execute(Stat, Stat(sibling, sub)).assertNotCapable()
            fs.execute(Rename, Rename(tempFolderDirectoryFd, "file".toVirtualPath(), sub, sibling)).assertNotCapable()
            fs.execute(Hardlink, Hardlink(sub, sibling, tempFolderDirectoryFd, "new".toVirtualPath(), false))
                .assertNotCapable()
        }
    }
}
