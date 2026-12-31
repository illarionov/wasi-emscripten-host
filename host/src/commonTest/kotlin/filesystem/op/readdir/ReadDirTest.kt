/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readdir

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_FIRST_PREOPEN_FD
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.createSymlink
import at.released.weh.filesystem.testutil.createTestFile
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
            assertThat(fileSystem.readRoot().map { it.name to it.type })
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
            val entries = fs.readRoot()
            assertThat(entries.map(DirEntry::name).sorted()).isEqualTo((names + listOf(".", "..")).sorted())

            // Resume near the end using the cookie from the original listing.
            val lastRead = entries.size - 10
            val resumed = fs.readRoot(Cookie(entries[lastRead].cookie))
            assertThat(resumed.map(DirEntry::name)).isEqualTo(entries.drop(lastRead + 1).map(DirEntry::name))
        }
    }

    private fun FileSystem.readRoot(
        start: DirSequenceStartPosition = DirSequenceStartPosition.Start,
    ): List<DirEntry> = execute(ReadDirFd, ReadDirFd(WASI_FIRST_PREOPEN_FD, start))
        .getOrElse { fail(it.message) }
        .use(DirEntrySequence::toList)
}
