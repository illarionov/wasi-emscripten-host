/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.function

import arrow.core.getOrElse
import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.op.readdir.ReadDirFd
import at.released.weh.filesystem.test.fixtures.TestFileSystem
import at.released.weh.filesystem.test.fixtures.readdir.TestDirEntry.TEST_CURRENT_DIR_ENTRY
import at.released.weh.filesystem.test.fixtures.readdir.TestDirEntry.TEST_PARENT_DIR_ENTRY
import at.released.weh.host.test.fixtures.TestEmbedderHost
import at.released.weh.wasi.preview1.ext.DIRENT_PACKED_SIZE
import at.released.weh.wasi.preview1.function.FdReaddirFunctionHandle.Companion.packDirEntriesToMemory
import at.released.weh.wasi.preview1.type.Errno.IO
import at.released.weh.wasi.preview1.type.Filetype
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.readByteString
import kotlinx.io.readIntLe
import kotlinx.io.readLongLe
import kotlin.test.Test

public class FdReaddirFunctionHandleTest {
    @Test
    fun read_error_while_resuming_returns_io_and_closes_the_sequence() {
        var closed = false
        val entries = object : DirEntrySequence {
            override fun iterator(): Iterator<DirEntry> = sequence<DirEntry> {
                throw IOException("Failed to resume directory scan")
            }.iterator()

            override fun close() {
                closed = true
            }

            override fun toString(): String = "Failing directory sequence"
        }
        val fileSystem = TestFileSystem().apply {
            onOperation(ReadDirFd) { entries.right() }
        }
        val handle = FdReaddirFunctionHandle(TestEmbedderHost(fileSystem = fileSystem))
        val memory = TestMemory(128)

        val errno = handle.execute(memory, fd = 5, bufAddr = 0, bufLen = 64, cookie = 3, expectedSizeAddr = 64)

        // WASI reports the read failure and releases the directory sequence.
        assertThat(errno).isEqualTo(IO)
        assertThat(closed).isTrue()
    }

    @Test
    fun packDirEntriesToMemory_should_pack_entries() {
        val testDirEntry = DirEntry(
            name = "testEntry",
            type = REGULAR_FILE,
            inode = 10,
            cookie = 11,
        )
        val dirEntries = sequenceOf(TEST_CURRENT_DIR_ENTRY, TEST_PARENT_DIR_ENTRY, testDirEntry)
        val maxSize = 1024

        val memory = TestMemory(maxSize)

        val bytesWritten = packDirEntriesToMemory(dirEntries, memory, 0, maxSize).getOrElse { error(it) }

        val expectedSize = dirEntries.sumOf { DIRENT_PACKED_SIZE + it.name.length }
        assertThat(bytesWritten).isEqualTo(expectedSize)

        Buffer().apply { write(memory.bytes) }.run {
            validateDirEntry(TEST_CURRENT_DIR_ENTRY, Filetype.DIRECTORY)
            validateDirEntry(TEST_PARENT_DIR_ENTRY, Filetype.DIRECTORY)
            validateDirEntry(testDirEntry, Filetype.REGULAR_FILE)
        }
    }

    @Test
    fun invalidNameIsSkippedWithoutConsumingGuestBufferSpace() {
        val invalid = DirEntry("a\uD800", REGULAR_FILE, inode = 1, cookie = 2)
        val valid = DirEntry("a\uFFFD", REGULAR_FILE, inode = 2, cookie = 3)
        val entries = sequenceOf(invalid, valid)
        val memory = TestMemory(DIRENT_PACKED_SIZE + valid.name.encodeToByteArray().size)

        val written = packDirEntriesToMemory(entries, memory, 0, memory.size).getOrElse { error(it) }

        assertThat(written).isEqualTo(memory.size)
        Buffer().apply { write(memory.bytes) }.validateDirEntry(valid, Filetype.REGULAR_FILE)
    }

    @Test
    fun packDirEntriesToMemory_test_exact_max_size() {
        val dirEntries = sequenceOf(TEST_CURRENT_DIR_ENTRY, TEST_PARENT_DIR_ENTRY)
        val maxSize = dirEntries.sumOf { DIRENT_PACKED_SIZE + it.name.length }

        val memory = TestMemory(maxSize)

        val bytesWritten = packDirEntriesToMemory(dirEntries, memory, 0, maxSize).getOrElse { error(it) }

        assertThat(bytesWritten).isEqualTo(maxSize)
        Buffer().apply { write(memory.bytes) }.run {
            validateDirEntry(TEST_CURRENT_DIR_ENTRY, Filetype.DIRECTORY)
            validateDirEntry(TEST_PARENT_DIR_ENTRY, Filetype.DIRECTORY)
        }
    }

    @Test
    fun packDirEntriesToMemory_test_truncation() {
        val entry = DirEntry(name = "café", type = REGULAR_FILE, inode = 0x12345678, cookie = 0xabcdef)
        val entries = sequenceOf(TEST_CURRENT_DIR_ENTRY, entry)
        val full = TestMemory(128)
        val size = packDirEntriesToMemory(entries, full, 0, full.size).getOrElse { error(it) }

        // Try every cut, including inside the final multi-byte character.
        for (limit in 0..size) {
            val memory = TestMemory(size + 2)
            val expected = memory.bytes.copyOf()
            full.bytes.copyInto(expected, destinationOffset = 1, endIndex = limit)

            val written = packDirEntriesToMemory(entries, memory, 1, limit).getOrElse { error(it) }

            assertThat(written).isEqualTo(limit)
            assertThat(memory.bytes).isEqualTo(expected)
        }
    }

    private fun Buffer.validateDirEntry(dirEntry: DirEntry, expectedType: Filetype) = run {
        assertThat(readLongLe()).isEqualTo(dirEntry.cookie)
        assertThat(readLongLe()).isEqualTo(dirEntry.inode)
        val nameSize = dirEntry.name.encodeToByteArray().size
        assertThat(readIntLe()).isEqualTo(nameSize)
        assertThat(readIntLe()).isEqualTo(expectedType.code)
        assertThat(readByteString(nameSize).decodeToString()).isEqualTo(dirEntry.name)
    }
}
