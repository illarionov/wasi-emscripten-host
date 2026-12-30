/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readwrite

import arrow.core.getOrElse
import arrow.core.right
import assertk.assertThat
import assertk.assertions.endsWith
import assertk.assertions.isEqualTo
import assertk.assertions.isIn
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.NOTCAPABLE
import at.released.weh.filesystem.model.Whence.CUR
import at.released.weh.filesystem.model.Whence.SET
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDWR
import at.released.weh.filesystem.op.opencreate.OpenFileFlags
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.Position
import at.released.weh.filesystem.op.seek.SeekFd
import at.released.weh.filesystem.op.setfdflags.SetFdFlags
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.getDefaultTestEngine
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.test.ignore.annotations.IgnoreJvm
import at.released.weh.test.ignore.annotations.IgnoreMingw
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.fail

private const val RECORDS_PER_WRITER = 128

class WriteFdAppendTest : BaseFileSystemIntegrationTest() {
    @Test
    fun appending_multiple_buffers_should_advance_the_position_past_all_written_bytes() {
        withOpenFile(FD_APPEND) { fs, fd ->
            // Both buffers are appended even though the cursor starts at zero.
            val append = WriteFd(fd, buffers("d", "e"))
            assertThat(fs.execute(WriteFd, append)).isEqualTo(2UL.right())
            assertThat(fs.execute(SeekFd, SeekFd(fd, 0, CUR))).isEqualTo(5L.right())
        }

        // The original content must remain intact.
        assertThat(tempFolder.readFileContentToString()).isEqualTo("abcde")
    }

    @Test
    fun positional_write_with_multiple_buffers_should_ignore_append_and_preserve_the_current_position() {
        withOpenFile(FD_APPEND) { fs, fd ->
            fs.execute(SeekFd, SeekFd(fd, 1, SET)).getOrElse { fail(it.message) }

            // Both buffers are written at the requested offset, and the cursor stays at one.
            val overwrite = WriteFd(fd, buffers("A", "B"), Position(0))
            assertThat(fs.execute(WriteFd, overwrite)).isEqualTo(2UL.right())
            assertThat(fs.execute(SeekFd, SeekFd(fd, 0, CUR))).isEqualTo(1L.right())
        }

        // Only the first two bytes should change.
        assertThat(tempFolder.readFileContentToString()).isEqualTo("ABc")
    }

    @Test
    fun clearing_append_restores_writes_at_the_current_position() {
        withOpenFile(FD_APPEND) { fs, fd ->
            fs.execute(SeekFd, SeekFd(fd, 1, SET)).getOrElse { fail(it.message) }
            fs.execute(SetFdFlags, SetFdFlags(fd, 0)).getOrElse { fail(it.message) }
            fs.execute(WriteFd, WriteFd(fd, buffers("B"))).getOrElse { fail(it.message) }
        }

        // The write should overwrite the byte at the selected position.
        assertThat(tempFolder.readFileContentToString()).isEqualTo("aBc")
    }

    @Test
    fun enabling_append_redirects_the_next_write_to_eof() {
        withOpenFile(0) { fs, fd ->
            fs.execute(SetFdFlags, SetFdFlags(fd, FD_APPEND)).getOrElse { fail(it.message) }
            fs.execute(WriteFd, WriteFd(fd, buffers("!"))).getOrElse { fail(it.message) }
        }

        // The new flag takes effect on the already open descriptor.
        assertThat(tempFolder.readFileContentToString()).isEqualTo("abc!")
    }

    @Test
    fun failed_append_preserves_the_current_position() {
        withOpenFile(FD_APPEND, O_RDONLY) { fs, fd ->
            fs.execute(SeekFd, SeekFd(fd, 1, SET)).getOrElse { fail(it.message) }
            listOf(
                buffers("!"),
                buffers("!", "?"),
            ).forEach { data ->
                val result = fs.execute(WriteFd, WriteFd(fd, data))

                // Windows reports NOTCAPABLE for a write to a read-only descriptor.
                assertThat(result.leftOrNull()?.errno).isIn(BADF, NOTCAPABLE)

                // Both single-buffer and vectored writes must leave the cursor at the selected offset.
                assertThat(fs.execute(SeekFd, SeekFd(fd, 0, CUR))).isEqualTo(1L.right())
            }
        }
    }

    // Linux appends all buffers in one pwritev2 call with RWF_APPEND. Apple uses writev with O_APPEND.
    @Test
    @IgnoreJvm // NIO seeks to EOF separately from the write.
    @IgnoreMingw // Windows writes each buffer separately.
    fun concurrent_appends_from_independent_descriptors_preserve_every_record() {
        val file = tempFolder.createTestFile(content = "")
        val records = List(2) { writer -> List(RECORDS_PER_WRITER) { index -> "$writer:$index" } }
        FileSystem(getDefaultTestEngine<Nothing>()) {
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(tempFolder.path().toString())
        }.use { fs ->
            // Independent opens give each writer its own file position.
            val open = Open.createForTestFile(file, fdflags = FD_APPEND)
            val descriptors = records.map { fs.execute(Open, open).getOrElse { fail(it.message) } }
            runBlocking {
                val start = Job()
                descriptors.forEachIndexed { writer, fd ->
                    launch(Dispatchers.Default, start = UNDISPATCHED) {
                        start.join()
                        for (record in records[writer]) {
                            val write = WriteFd(fd, buffers(record, "\n"))
                            fs.execute(WriteFd, write).getOrElse { fail(it.message) }
                        }
                    }
                }
                start.complete()
            }
        }

        // Writers may interleave records, but each pair of vectors must stay together.
        val content = tempFolder.readFileContentToString()
        assertThat(content).endsWith("\n")
        assertThat(content.removeSuffix("\n").lines().sorted()).isEqualTo(records.flatten().sorted())
    }

    private fun withOpenFile(
        fdFlags: Fdflags,
        openFlags: OpenFileFlags = O_RDWR,
        block: (FileSystem, FileDescriptor) -> Unit,
    ) {
        val file = tempFolder.createTestFile(content = "abc")
        createTestFileSystem().use { fs ->
            val request = Open.createForTestFile(file, openFlags, fdFlags)
            val fd = fs.execute(Open, request).getOrElse { fail(it.message) }
            block(fs, fd)
        }
    }

    private fun buffers(vararg parts: String) = parts.map { FileSystemByteBuffer(it.encodeToByteArray()) }
}
