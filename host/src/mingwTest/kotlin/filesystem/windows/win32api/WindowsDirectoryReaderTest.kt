/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_FIRST_PREOPEN_FD
import at.released.weh.filesystem.model.Filetype.DIRECTORY
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.model.Filetype.SYMBOLIC_LINK
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.readdir.ReadDirFd
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.createSymlink
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.createfile.windowsNtOpenDirectory
import at.released.weh.filesystem.windows.win32api.fileinfo.WindowsDirectoryReader
import kotlin.test.Test
import kotlin.test.fail

class WindowsDirectoryReaderTest : BaseFileSystemIntegrationTest() {
    @Test
    fun the_64_bit_format_should_preserve_names_and_symlink_types_across_batches() {
        tempFolder.createTestDirectory("dir")
        tempFolder.createTestFile("файл", "")
        createSymlink("dir", tempFolder.path("link"), SYMLINK_TO_DIRECTORY)

        val path = windowsDosPathNameToNtPathName(tempFolder.path().toString()).getOrElse { fail(it.toString()) }
        val handle = windowsNtOpenDirectory(NtPath.Absolute(path)).getOrElse { fail(it.message) }
        try {
            // Force FileIdBothDirectoryInfo even on volumes supporting 128-bit file IDs.
            val reader = WindowsDirectoryReader(handle, bufferSize = 512, extended = false)
            val entries = generateSequence { reader.readNext().getOrElse { fail(it.message) } }
            assertThat(entries.map { it.name to it.type }.toList()).containsExactlyInAnyOrder(
                "." to DIRECTORY,
                ".." to DIRECTORY,
                "dir" to DIRECTORY,
                "link" to SYMBOLIC_LINK,
                "файл" to REGULAR_FILE,
            )
        } finally {
            handle.close()
        }
    }

    @Test
    fun closing_the_guest_descriptor_should_leave_an_open_listing_usable() {
        tempFolder.createTestFile("file", "")
        createTestFileSystem().use { fs ->
            val fd = WASI_FIRST_PREOPEN_FD
            fs.execute(ReadDirFd, ReadDirFd(fd)).getOrElse { fail(it.message) }.use { entries ->
                fs.execute(CloseFd, CloseFd(fd)).getOrElse { fail(it.message) }

                // The sequence owns a separate handle even before the first batch is read.
                assertThat(entries.map { it.name }.toList()).containsExactlyInAnyOrder(".", "..", "file")
            }
        }
    }
}
