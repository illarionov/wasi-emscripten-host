/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.fdresource.stdio

import arrow.core.right
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import at.released.weh.common.api.Logger
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDERR_FD
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDIN_FD
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDOUT_FD
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.fdrenumber.Fdrenumber
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.filesystem.stdio.StdioSink
import at.released.weh.filesystem.stdio.StdioSource
import at.released.weh.filesystem.test.fixtures.stdio.TestSinkProvider
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.host.EmbedderHost
import kotlin.test.Test

class StdioLifetimeTest {
    @Test
    fun renumbering_should_log_a_close_failure_and_keep_the_replacement() {
        val warnings = mutableListOf<String>()
        val output = TestSinkProvider()
        val errorOutput = TestSinkProvider()
        val failingSink = object : StdioSink by errorOutput.sink {
            override fun close() = error("Failed to close stderr")
        }
        EmbedderHost {
            logger = object : Logger by Logger {
                override fun withTag(tag: String): Logger = this
                override fun w(throwable: Throwable?, message: () -> String) {
                    warnings += message()
                }
            }
            stdout = output
            stderr = StdioSink.Provider { failingSink }
            fileSystem { currentWorkingDirectoryConfig = CurrentWorkingDirectoryConfig.Inactive }
        }.use { host ->
            val fs = host.fileSystem
            val buffer = FileSystemByteBuffer(byteArrayOf(65))
            val writeToStderr = WriteFd(WASI_STDERR_FD, listOf(buffer))
            assertThat(fs.execute(WriteFd, writeToStderr)).isEqualTo(1UL.right())

            // Closing stderr fails after stdout has already replaced it.
            assertThat(fs.execute(Fdrenumber, Fdrenumber(WASI_STDOUT_FD, WASI_STDERR_FD))).isEqualTo(Unit.right())
            assertThat(warnings.single()).contains("fd_renumber", "fd $WASI_STDERR_FD", "Failed to close stderr")

            // The new descriptor writes to stdout and the old descriptor is free.
            assertThat(fs.execute(WriteFd, writeToStderr)).isEqualTo(1UL.right())
            val error = fs.execute(Fdrenumber, Fdrenumber(WASI_STDERR_FD, WASI_STDOUT_FD)).leftOrNull()
            assertThat(error?.errno).isEqualTo(BADF)
        }
        assertThat(output.readContent()).isEqualTo("A")
    }

    @Test
    fun closing_stdin_keeps_stdout_available_for_its_first_write() {
        val output = TestSinkProvider()
        DefaultTestFileSystem<FileSystemEngineConfig> {
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Inactive
            stdio { stdoutProvider = output }
        }.use { fs ->
            assertThat(fs.execute(CloseFd, CloseFd(WASI_STDIN_FD))).isEqualTo(Unit.right())

            val buffer = FileSystemByteBuffer(byteArrayOf(65))
            // Only the closed descriptor becomes unavailable.
            val error = fs.execute(ReadFd, ReadFd(WASI_STDIN_FD, listOf(buffer))).leftOrNull()
            assertThat(error?.errno).isEqualTo(BADF)
            assertThat(fs.execute(WriteFd, WriteFd(WASI_STDOUT_FD, listOf(buffer)))).isEqualTo(1UL.right())
        }
        assertThat(output.readContent()).isEqualTo("A")
    }

    @Test
    fun renumbering_stdout_over_stdin_keeps_both_streams_open_until_shutdown() {
        val input = TestSourceProvider("AB")
        val output = TestSinkProvider()
        var sourceCloses = 0
        var sinkCloses = 0
        val source = object : StdioSource by input.source {
            override fun close() {
                sourceCloses += 1
            }
        }
        val sink = object : StdioSink by output.sink {
            override fun close() {
                sinkCloses += 1
            }
        }

        DefaultTestFileSystem<FileSystemEngineConfig> {
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Inactive
            stdio {
                stdinProvider = StdioSource.Provider { source }
                stdoutProvider = StdioSink.Provider { sink }
            }
        }.use { fs ->
            val buffer = FileSystemByteBuffer(ByteArray(1))
            val read = ReadFd(WASI_STDIN_FD, listOf(buffer))
            assertThat(fs.execute(ReadFd, read)).isEqualTo(1UL.right())
            assertThat(fs.execute(WriteFd, WriteFd(WASI_STDOUT_FD, listOf(buffer)))).isEqualTo(1UL.right())

            // Replacing one owner leaves the console usable through the surviving descriptor.
            assertThat(fs.execute(Fdrenumber, Fdrenumber(WASI_STDOUT_FD, WASI_STDIN_FD))).isEqualTo(Unit.right())
            assertThat(fs.execute(ReadFd, read)).isEqualTo(1UL.right())
            assertThat(fs.execute(WriteFd, WriteFd(WASI_STDIN_FD, listOf(buffer)))).isEqualTo(1UL.right())
            assertThat(sourceCloses).isEqualTo(0)
            assertThat(sinkCloses).isEqualTo(0)
        }

        // Shutdown closes each initialized stream once.
        assertThat(output.readContent()).isEqualTo("AB")
        assertThat(sourceCloses).isEqualTo(1)
        assertThat(sinkCloses).isEqualTo(1)
    }
}
