/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readdir

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_FIRST_PREOPEN_FD
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.fdrenumber.Fdrenumber
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.createSymlink
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestDirectory
import at.released.weh.filesystem.testutil.path
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.fail

class ReadDirTest : BaseFileSystemIntegrationTest() {
    @Test
    public fun read_dir_should_work() {
        val root: Path = tempFolder.path()

        SystemFileSystem.run {
            createDirectories(Path(root, "dir1"))
            createDirectories(Path(root, "dir1/dir12"))
            createDirectories(Path(root, "dir2"))
            createSymlink("dir2", Path(root, "dir3"), SYMLINK_TO_DIRECTORY)
            sink(Path(root, "file1")).close()
        }

        createTestFileSystem().use { fileSystem ->
            assertThat(fileSystem.readPage().map { it.name to it.type })
                .containsExactlyInAnyOrder(
                    "." to Filetype.DIRECTORY,
                    ".." to Filetype.DIRECTORY,
                    "dir1" to Filetype.DIRECTORY,
                    "dir2" to Filetype.DIRECTORY,
                    "dir3" to Filetype.SYMBOLIC_LINK,
                    "file1" to Filetype.REGULAR_FILE,
                )
        }
    }

    @Test
    fun reading_a_large_directory_should_return_each_unicode_name_once() {
        // Vary record lengths and include a UTF-16 surrogate pair in every name.
        val names = List(160) { index -> "тест-🌱-$index-" + "x".repeat(index % 40) }
        names.forEach { tempFolder.createTestFile(it, "") }

        createTestFileSystem().use { fs ->
            val entries = fs.readPage()
            assertThat(entries.map(DirEntry::name).sorted()).isEqualTo((names + listOf(".", "..")).sorted())

            // Resume near the end using the cookie from the original listing.
            val lastRead = entries.size - 10
            val resumed = fs.readPage(start = Cookie(entries[lastRead].cookie))
            assertThat(resumed.map(DirEntry::name)).isEqualTo(entries.drop(lastRead + 1).map(DirEntry::name))
        }
    }

    @Test
    fun overlapping_directory_listings_should_be_independent() {
        // Exceed the native readdir buffer so the first stream has to refill it after the second reaches EOF.
        val suffix = "x".repeat(112)
        val names = List(512) { "file-$it-$suffix" }
        names.forEach { tempFolder.createTestFile(it, "") }
        val expected = (names + listOf(".", "..")).sorted()

        createTestFileSystem().use { fs ->
            fs.openListing().use { first ->
                val iterator = first.iterator()
                val prefix = List(3) { iterator.next().name }

                // A second listing on the same descriptor starts at the beginning.
                assertThat(fs.readPage().map(DirEntry::name).sorted()).isEqualTo(expected)

                // The first listing must still return every remaining entry exactly once.
                val allNames = prefix + iterator.asSequence().map(DirEntry::name)
                assertThat(allNames).hasSize(expected.size)
                assertThat(allNames.sorted()).isEqualTo(expected)
            }
        }
    }

    @Test
    fun retrying_a_partial_entry_should_preserve_the_rest_of_the_listing() {
        repeat(5) { tempFolder.createTestFile("entry-$it", "") }
        createTestFileSystem().use { fs ->
            val expected = fs.readPage()
            val first = fs.readPage(limit = 3)

            // Only two entries fitted completely. Retry the third entry with the preceding cookie.
            val retry = fs.readPage(start = Cookie(first[1].cookie), limit = 1).single()
            assertThat(retry).isEqualTo(first[2])

            // Subsequent pages must neither skip nor duplicate the next entry.
            val remaining = fs.readPage(start = Cookie(retry.cookie))
            assertThat(first + remaining).isEqualTo(expected)
        }
    }

    @Test
    fun renumbering_a_directory_should_preserve_its_listing() {
        val source = tempFolder.createTestDirectory("source")
        val target = tempFolder.createTestDirectory("target")
        tempFolder.createTestFile("source/one", "")
        tempFolder.createTestFile("target/two", "")
        createTestFileSystem().use { fs ->
            val from = fs.execute(Open, Open.createForTestDirectory(source)).getOrElse { fail(it.message) }
            val to = fs.execute(Open, Open.createForTestDirectory(target)).getOrElse { fail(it.message) }
            val first = fs.readPage(from, limit = 1).single()
            fs.readPage(to, limit = 1)
            fs.execute(Fdrenumber, Fdrenumber(from, to)).getOrElse { fail(it.message) }

            // The destination number now continues the source listing.
            val rest = fs.readPage(to, Cookie(first.cookie))
            assertThat((listOf(first) + rest).map(DirEntry::name)).containsExactlyInAnyOrder(".", "..", "one")
        }
    }

    private fun FileSystem.readPage(
        fd: FileDescriptor = WASI_FIRST_PREOPEN_FD,
        start: DirSequenceStartPosition = DirSequenceStartPosition.Start,
        limit: Int = Int.MAX_VALUE,
    ): List<DirEntry> = openListing(fd, start).use { it.take(limit).toList() }

    private fun FileSystem.openListing(
        fd: FileDescriptor = WASI_FIRST_PREOPEN_FD,
        start: DirSequenceStartPosition = DirSequenceStartPosition.Start,
    ): DirEntrySequence = execute(ReadDirFd, ReadDirFd(fd, start)).getOrElse { fail(it.message) }
}
