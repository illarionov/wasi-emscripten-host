/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.common

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.model.FileSystemErrno.LOOP
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.model.Filetype.SYMBOLIC_LINK
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_FILE
import at.released.weh.filesystem.testutil.assertNotCapable
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.getDefaultTestEngine
import at.released.weh.filesystem.testutil.restrictedFileSystem
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.ignore.annotations.IgnoreMingw
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget
import at.released.weh.test.ignore.annotations.dynamic.checkIfShouldBeIgnored
import kotlin.test.Test
import kotlin.test.fail

class RestrictedPathTest : BaseFileSystemIntegrationTest() {
    @Test
    fun inspecting_an_outside_link_without_following_it_is_allowed() {
        restrictedFileSystem().use { fs ->
            val link = "outside-dir-link".toVirtualPath()
            val stat = fs.execute(Stat, Stat(link, followSymlinks = false)).getOrElse { fail(it.message) }
            val target = fs.execute(ReadLink, ReadLink(link)).getOrElse { fail(it.message) }

            // The link belongs to the guest even though its target does not.
            assertThat(stat.type).isEqualTo(SYMBOLIC_LINK)
            assertThat(target.toString()).isEqualTo("../outside")
        }
    }

    @Test
    fun hardlink_without_follow_preserves_the_symlink() {
        restrictedFileSystem {
            createTestSymlink("../outside/file", "root/outside-file-link", SYMLINK_TO_FILE)
        }.use { fs ->
            val base = tempFolderDirectoryFd
            val copy = "copy".toVirtualPath()
            val link = Hardlink(base, "outside-file-link".toVirtualPath(), base, copy, false)
            fs.execute(Hardlink, link).getOrElse { fail(it.message) }

            // The new entry still names the symlink. Its target remains outside the root.
            val target = fs.execute(ReadLink, ReadLink(copy)).getOrElse { fail(it.message) }
            assertThat(target.toString()).isEqualTo("../outside/file")
            fs.execute(Stat, Stat(copy)).assertNotCapable()
        }
    }

    @Test
    @IgnoreMingw // Hard links on Windows have different nodes.
    fun relative_links_can_refer_to_a_sibling_inside_the_root() {
        if (checkIfShouldBeIgnored(setOf(DynamicIgnoreTarget.JVM_ON_WINDOWS))) {
            return
        }

        restrictedFileSystem {
            createTestDirectory("root/sub")
            createTestSymlink("../file", "root/sub/source", SYMLINK_TO_FILE)
        }.use { fs ->
            val base = tempFolderDirectoryFd
            val source = "sub/source".toVirtualPath()
            val target = "new".toVirtualPath()
            fs.execute(
                Hardlink,
                Hardlink(
                    oldBaseDirectory = base,
                    oldPath = source,
                    newBaseDirectory = base,
                    newPath = target,
                    followSymlinks = true,
                ),
            ).getOrElse { fail(it.message) }

            // Following the source must link the file itself.
            val original = fs.execute(Stat, Stat(source)).getOrElse { fail(it.message) }
            val linked = fs.execute(Stat, Stat(target, followSymlinks = false)).getOrElse { fail(it.message) }
            assertThat(linked.inode).isEqualTo(original.inode)
        }
    }

    @Test
    fun missing_parents_and_link_loops_keep_their_errors() {
        restrictedFileSystem {
            createTestSymlink("cycle", "root/cycle", SYMLINK_TO_FILE)
        }.use { fs ->
            // Lookup failures within the root keep the filesystem error.
            assertThat(fs.execute(Stat, Stat("missing/file".toVirtualPath())).leftOrNull()?.errno).isEqualTo(NOENT)
            assertThat(fs.execute(Stat, Stat("cycle".toVirtualPath())).leftOrNull()?.errno).isEqualTo(LOOP)
        }
    }

    @Test
    @IgnoreMingw // WindowsStat uses restricted attribute lookup even with root access.
    fun unrestricted_access_can_follow_a_link_outside_the_working_directory() {
        val root = tempFolder.createTestDirectory("root")
        tempFolder.createTestFile("file", "outside")
        tempFolder.createTestSymlink("../file", "root/link", SYMLINK_TO_FILE)
        DefaultTestFileSystem(engine = getDefaultTestEngine()) {
            unrestricted = true
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(root.toString())
        }.use { fs ->
            val stat = fs.execute(Stat, Stat("link".toVirtualPath())).getOrElse { fail(it.message) }
            assertThat(stat.size).isEqualTo("outside".length.toLong())
        }
    }
}
