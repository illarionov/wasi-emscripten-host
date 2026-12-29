/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readdir

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_FIRST_PREOPEN_FD
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_DIRECTORY
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.path
import kotlin.test.Test
import kotlin.test.fail

class ParentDirectoryEntryTest : BaseFileSystemIntegrationTest() {
    private val root = WASI_FIRST_PREOPEN_FD

    @Test
    fun a_preopened_directory_should_be_its_own_parent() {
        val directory = tempFolder.createTestDirectory()
        DefaultTestFileSystem<FileSystemEngineConfig> {
            addPreopenedDirectory(directory.toString(), "/data")
        }.use { fs ->
            val entries = fs.entries(root)
            assertThat(entries.getValue("..").inode).isEqualTo(entries.getValue(".").inode)
        }
    }

    @Test
    fun reopening_the_root_should_preserve_its_parent_after_closing_the_preopen() {
        createTestFileSystem().use { fs ->
            val reopened = fs.openDirectory(".")
            fs.execute(CloseFd, CloseFd(root)).getOrElse { fail(it.message) }

            // The reopened descriptor still refers to the root of the same mapping.
            val entries = fs.entries(reopened)
            assertThat(entries.getValue("..").inode).isEqualTo(entries.getValue(".").inode)
        }
    }

    @Test
    fun returning_to_the_root_through_a_child_should_preserve_its_parent() {
        tempFolder.createTestDirectory("child")
        createTestFileSystem().use { fs ->
            val reopened = fs.openDirectory("child/..")
            val entries = fs.entries(reopened)

            // The resolved directory is the root even though the path does not look like ".".
            assertThat(entries.getValue("..").inode).isEqualTo(fs.entries(root).getValue(".").inode)
        }
    }

    @Test
    fun resuming_a_root_listing_should_keep_the_same_inode_for_both_entries() {
        createTestFileSystem().use { fs ->
            // Native directory streams can return "." and ".." in either order.
            val (first, second) = fs.entries(root).values.filter { it.name == "." || it.name == ".." }
            val resumed = fs.entries(root, Cookie(first.cookie))
            assertThat(resumed.getValue(second.name).inode).isEqualTo(first.inode)
        }
    }

    @Test
    fun a_nested_directory_should_report_its_actual_parent() {
        tempFolder.createTestDirectory("parent/child")
        createTestFileSystem().use { fs ->
            val parent = fs.entries(fs.openDirectory("parent"))
            val child = fs.entries(fs.openDirectory("parent/child"))

            // The parent is inside the mapping and is distinct from both the child and the root.
            assertThat(child.getValue("..").inode).isEqualTo(parent.getValue(".").inode)
            assertThat(child.getValue("..").inode).isNotEqualTo(child.getValue(".").inode)
        }
    }

    @Test
    fun the_same_directory_should_have_a_different_parent_in_each_mapping() {
        val child = tempFolder.createTestDirectory("child")
        DefaultTestFileSystem<FileSystemEngineConfig> {
            addPreopenedDirectory(tempFolder.path().toString(), "/parent")
            addPreopenedDirectory(child.toString(), "/child")
        }.use { fs ->
            val parent = fs.entries(root)
            val nested = fs.entries(fs.openDirectory("child"))
            val mounted = fs.entries(root + 1)

            // Only the descriptor opened through /parent can see the host parent.
            assertThat(nested.getValue("..").inode).isEqualTo(parent.getValue(".").inode)
            assertThat(mounted.getValue("..").inode).isEqualTo(nested.getValue(".").inode)
        }
    }

    @Test
    fun unrestricted_preopens_should_keep_the_host_parent() {
        val child = tempFolder.createTestDirectory()
        DefaultTestFileSystem<FileSystemEngineConfig> {
            unrestricted = true
            addPreopenedDirectory(tempFolder.path().toString(), "/parent")
            addPreopenedDirectory(child.toString(), "/child")
        }.use { fs ->
            val parent = fs.entries(root)
            val entries = fs.entries(root + 1)
            assertThat(entries.getValue("..").inode).isEqualTo(parent.getValue(".").inode)
        }
    }

    private fun FileSystem.openDirectory(path: String): FileDescriptor =
        execute(Open, Open(path.toVirtualPath(), DirectoryFd(root), O_DIRECTORY, 0)).getOrElse { fail(it.message) }

    private fun FileSystem.entries(
        fd: FileDescriptor,
        start: DirSequenceStartPosition = DirSequenceStartPosition.Start,
    ): Map<String, DirEntry> = execute(ReadDirFd, ReadDirFd(fd, start)).getOrElse { fail(it.message) }.use { entries ->
        entries.associateBy(DirEntry::name)
    }
}
