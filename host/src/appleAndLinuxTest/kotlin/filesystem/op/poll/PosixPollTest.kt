/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.poll

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDIN_FD
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.READ
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.stdio.PosixFdSource
import at.released.weh.filesystem.stdio.StdioSource
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cValuesOf
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import platform.posix.close
import platform.posix.pipe
import platform.posix.write
import kotlin.test.Test
import kotlin.test.fail

class PosixPollTest {
    private val read = FileDescriptorSubscription(userdata = 17, fileDescriptor = WASI_STDIN_FD, type = READ)

    @Test
    fun poll_returns_native_readiness_without_a_timer() = memScoped {
        // Darwin can report POLLNVAL for /dev/null. A pipe with buffered data is readable on both platforms.
        val fds = allocArray<IntVar>(2)
        check(pipe(fds) == 0) { "Cannot create pipe" }
        try {
            // The writer stays open, so only read readiness should be reported.
            check(write(fds[1], cValuesOf(1.toByte(), 2.toByte()), 2uL) == 2L)
            assertThat(pollStdin(fds[0])).isEqualTo(read.toEvent(bytesAvailable = 2))
        } finally {
            close(fds[0])
            close(fds[1])
        }
    }

    @Test
    fun polling_an_empty_pipe_after_the_writer_closes_should_report_hangup() = memScoped {
        val fds = allocArray<IntVar>(2)
        check(pipe(fds) == 0) { "Cannot create pipe" }
        try {
            // With no writer and no buffered data, the next read will return EOF immediately.
            check(close(fds[1]) == 0) { "Cannot close pipe writer" }
            assertThat(pollStdin(fds[0])).isEqualTo(read.toEvent(isHangup = true))
        } finally {
            close(fds[0])
        }
    }

    private fun pollStdin(fd: Int): Event {
        return DefaultTestFileSystem<FileSystemEngineConfig> {
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Inactive
            // Give guest stdin a native descriptor so the backend uses POSIX poll.
            stdio {
                stdinProvider = StdioSource.Provider { PosixFdSource.create(NativeFileFd(fd)) }
            }
        }.use { fs ->
            // A single read subscription exercises the wait path without a clock deadline.
            fs.execute(Poll, Poll(listOf(read))).getOrElse { fail("Poll failed: $it") }.single()
        }
    }
}
