/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.hardlink

import arrow.core.getOrElse
import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import assertk.tableOf
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.model.FileSystemErrno.EXIST
import at.released.weh.filesystem.model.FileSystemErrno.LOOP
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.model.Filetype.SYMBOLIC_LINK
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.op.stat.hasStableFileId
import at.released.weh.filesystem.op.stat.reportsLinkCount
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_FILE
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.getDefaultTestEngine
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isNotExists
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.JVM_ON_MACOS
import at.released.weh.test.ignore.annotations.dynamic.isCurrentSystem
import kotlin.test.Test
import kotlin.test.fail

class HardlinkTest : BaseFileSystemIntegrationTest() {
    @Test
    public fun hardlink_success_case() {
        tempFolder.createTestFile("testfile.txt", "Test content")
        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Hardlink,
                Hardlink(
                    oldBaseDirectory = tempFolderDirectoryFd,
                    oldPath = "testfile.txt".toVirtualPath(),
                    newBaseDirectory = tempFolderDirectoryFd,
                    newPath = "newfile.txt".toVirtualPath(),
                    followSymlinks = false,
                ),
            ).onLeft { error("Can not create hardlink: $it") }
        }

        val newFileContent = tempFolder.readFileContentToString("newfile.txt")

        assertThat(newFileContent).isEqualTo("Test content")
    }

    @Test
    fun hardlink_should_preserve_an_existing_destination() {
        tempFolder.createTestFile("source", "original")
        tempFolder.createTestSymlink("source", "symlink", SYMLINK_TO_FILE)
        tempFolder.createTestFile("target", "existing")

        createTestFileSystem().use { fs ->
            val base = tempFolderDirectoryFd
            for (source in listOf("source", "symlink")) {
                val request = Hardlink(base, source.toVirtualPath(), base, "target".toVirtualPath(), false)
                assertThat(fs.execute(Hardlink, request).leftOrNull()?.errno).isEqualTo(EXIST)
            }
        }

        assertThat(tempFolder.readFileContentToString("target")).isEqualTo("existing")
    }

    @Test
    fun linking_a_dangling_symlink_without_follow_should_preserve_the_symlink() {
        tempFolder.createTestSymlink("missing", "source", SYMLINK_TO_FILE)
        createTestFileSystem().use { fs ->
            val base = tempFolderDirectoryFd
            val destination = "new".toVirtualPath()
            val request = Hardlink(base, "source".toVirtualPath(), base, destination, followSymlinks = false)
            fs.execute(Hardlink, request).getOrElse { fail(it.message) }

            // A dangling target must remain readable as link text on every platform.
            val linked = fs.statEntry("new")
            assertThat(linked.type).isEqualTo(SYMBOLIC_LINK)
            val target = fs.execute(ReadLink, ReadLink(destination, base)).getOrElse { fail(it.message) }
            assertThat(target.toString()).isEqualTo("missing")

            // On macOS, NIO copies the symlink because Files.createLink would follow it.
            if (!JVM_ON_MACOS.isCurrentSystem()) {
                fs.assertSameFile("source", linked)
            }
        }
    }

    @Test
    fun following_a_regular_file_source_should_create_a_hardlink() {
        tempFolder.createTestFile("file", "Test content")
        createTestFileSystem().use { fs ->
            val base = tempFolderDirectoryFd
            val request = Hardlink(base, "file".toVirtualPath(), base, "new".toVirtualPath(), followSymlinks = true)
            fs.execute(Hardlink, request).getOrElse { fail(it.message) }
        }

        assertThat(tempFolder.readFileContentToString("new")).isEqualTo("Test content")
    }

    @Test
    fun following_a_symlink_with_unrestricted_access_should_link_its_target() {
        with(tempFolder) {
            createTestFile("file", "Test content")
            createTestSymlink("file", "source", SYMLINK_TO_FILE)
        }

        DefaultTestFileSystem(engine = getDefaultTestEngine()) {
            unrestricted = true
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(tempFolder.absolutePath().asString())
        }.use { fs ->
            val base = tempFolderDirectoryFd
            val destination = "new".toVirtualPath()
            val request = Hardlink(base, "source".toVirtualPath(), base, destination, followSymlinks = true)
            fs.execute(Hardlink, request).getOrElse { fail(it.message) }

            // Inspect the new entry itself to distinguish a hard link to the file from another symlink.
            val linked = fs.statEntry("new")
            assertThat(linked.type).isEqualTo(REGULAR_FILE)
            fs.assertSameFile("file", linked)
        }
        assertThat(tempFolder.readFileContentToString("new")).isEqualTo("Test content")
    }

    @Test
    fun following_an_unresolvable_symlink_should_preserve_the_lookup_error() {
        with(tempFolder) {
            createTestSymlink("missing", "dangling", SYMLINK_TO_FILE)
            createTestSymlink("cycle", "cycle", SYMLINK_TO_FILE)
        }

        createTestFileSystem().use { fs ->
            val base = tempFolderDirectoryFd
            tableOf("source", "errno")
                .row("dangling", NOENT)
                .row("cycle", LOOP)
                .forAll { source, errno ->
                    val request = Hardlink(
                        oldBaseDirectory = base,
                        oldPath = source.toVirtualPath(),
                        newBaseDirectory = base,
                        newPath = "new".toVirtualPath(),
                        followSymlinks = true,
                    )
                    // A failed source lookup leaves the destination absent.
                    assertThat(fs.execute(Hardlink, request).leftOrNull()?.errno).isEqualTo(errno)
                    assertThat(tempFolder.path("new")).isNotExists()
                }
        }
    }

    private fun FileSystem.statEntry(name: String): StructStat =
        execute(Stat, Stat(name.toVirtualPath(), tempFolderDirectoryFd, followSymlinks = false))
            .getOrElse { fail(it.message) }

    private fun FileSystem.assertSameFile(source: String, linked: StructStat) {
        val original = statEntry(source)
        val path = tempFolder.path(source)
        // Both directory entries must refer to the same object wherever the provider exposes its identity.
        assertThat(linked).all {
            prop(StructStat::deviceId).isEqualTo(original.deviceId)
            if (path.hasStableFileId()) {
                prop(StructStat::inode).isEqualTo(original.inode)
            }
        }
        if (path.reportsLinkCount()) {
            assertThat(original.links).isEqualTo(2L)
            assertThat(linked.links).isEqualTo(2L)
        }
    }
}
