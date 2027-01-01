/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.stat

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.readdir.ReadDirFd
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.fail

class InodeTest : BaseFileSystemIntegrationTest() {
    private val base = tempFolderDirectoryFd

    @Test
    fun stat_and_readdir_should_report_the_same_inode_as_the_open_file() {
        tempFolder.createTestFile("file", "content")
        createTestFileSystem().use { fs ->
            val inode = fs.inode(fs.openFile("file"))
            assertThat(fs.inode("file")).isEqualTo(inode)
            assertThat(fs.entryInode("file")).isEqualTo(inode)
        }
    }

    @Test
    fun renaming_a_file_should_keep_the_open_descriptor_and_new_name_consistent() {
        val stableId = tempFolder.createTestFile("file", "content").hasStableFileId()
        createTestFileSystem().use { fs ->
            val fd = fs.openFile("file")
            val original = fs.inode(fd)
            val rename = Rename(base, "file".toVirtualPath(), base, "moved".toVirtualPath())
            fs.execute(Rename, rename).getOrElse { fail(it.message) }

            // Both the original descriptor and a new one should agree with the new directory entry.
            val moved = fs.inode("moved")
            assertThat(fs.inode(fd)).isEqualTo(moved)
            assertThat(fs.inode(fs.openFile("moved"))).isEqualTo(moved)
            assertThat(fs.entryInode("moved")).isEqualTo(moved)

            // Providers without a file ID can derive the inode from the current name.
            if (stableId) {
                assertThat(moved).isEqualTo(original)
            }
        }
    }

    @Test
    fun hard_links_should_share_the_same_inode_when_file_ids_are_available() {
        val stableId = tempFolder.createTestFile("file", "content").hasStableFileId()
        createTestFileSystem().use { fs ->
            val original = fs.inode("file")
            val link = Hardlink(base, "file".toVirtualPath(), base, "link".toVirtualPath(), followSymlinks = false)
            fs.execute(Hardlink, link).getOrElse { fail(it.message) }

            // Adding a link changes the link count and ctime, but keeps the original file.
            assertThat(fs.inode("file")).isEqualTo(original)
            val linked = fs.inode("link")
            assertThat(fs.entryInode("link")).isEqualTo(linked)
            if (stableId) {
                assertThat(linked).isEqualTo(original)
            }
        }
    }

    private fun FileSystem.openFile(name: String): FileDescriptor =
        execute(Open, Open(name.toVirtualPath(), base, O_RDONLY, 0)).getOrElse { fail(it.message) }

    private fun FileSystem.inode(fd: FileDescriptor): Long =
        execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }.inode

    private fun FileSystem.inode(name: String): Long =
        execute(Stat, Stat(name.toVirtualPath(), base)).getOrElse { fail(it.message) }.inode

    private fun FileSystem.entryInode(name: String): Long =
        execute(ReadDirFd, ReadDirFd(base.fd)).getOrElse { fail(it.message) }.use { entries ->
            entries.single { it.name == name }.inode
        }
}

internal expect fun Path.hasStableFileId(): Boolean

internal expect fun Path.reportsLinkCount(): Boolean
