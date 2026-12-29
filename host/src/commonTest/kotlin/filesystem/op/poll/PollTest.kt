/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.poll

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.NonblockingPollError
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDIN_FD
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDOUT_FD
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.READ
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.WRITE
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.MONOTONIC
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Relative
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.stdio.StdioPollEvent
import at.released.weh.filesystem.stdio.StdioSource
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import kotlin.test.Test
import kotlin.test.fail

class PollTest {
    private val input = TestSourceProvider().source
    private val read = FileDescriptorSubscription(userdata = 17, fileDescriptor = WASI_STDIN_FD, type = READ)
    private val timer = ClockSubscription(userdata = 23, clock = MONOTONIC, timeout = Relative(0, 0))

    @Test
    fun polling_successive_chunks_should_report_readiness_without_hangup() {
        fileSystem { StdioPollEvent(bytesAvailable = input.buffer.size).right() }
            .use { fs ->
                listOf(
                    byteArrayOf(1),
                    byteArrayOf(2, 3),
                ).forEach { chunk ->
                    input.buffer.write(chunk)

                    // Poll must report the current chunk and leave it available for the next read.
                    assertThat(fs.poll()).isEqualTo(read.toEvent(bytesAvailable = chunk.size.toLong()))
                    fs.assertStdinContent(chunk)
                }
            }
    }

    @Test
    fun hangup_should_preserve_buffered_input() {
        val chunk = byteArrayOf(1, 2, 3)
        input.buffer.write(chunk)
        fileSystem { StdioPollEvent(bytesAvailable = input.buffer.size, isHangup = true).right() }.use { fs ->
            // The peer disconnected before the guest drained stdin.
            assertThat(fs.poll()).isEqualTo(read.toEvent(bytesAvailable = 3, isHangup = true))
            fs.assertStdinContent(chunk)

            // The hangup remains visible after the last byte has been read.
            assertThat(fs.poll()).isEqualTo(read.toEvent(isHangup = true))
        }
    }

    @Test
    fun input_error_should_report_io_without_hangup() {
        fileSystem { StdioPollEvent(errno = IO).right() }.use { fs ->
            // The error belongs to the read subscription.
            assertThat(fs.poll()).isEqualTo(read.toEvent(errno = IO))
        }
    }

    @Test
    fun polling_a_closed_descriptor_should_report_badf() {
        val write = FileDescriptorSubscription(userdata = 42, fileDescriptor = WASI_STDOUT_FD, type = WRITE)
        fileSystem { fail("Unexpected stdin poll") }.use { fs ->
            assertThat(fs.execute(CloseFd, CloseFd(WASI_STDOUT_FD))).isEqualTo(Unit.right())

            // The failed event must retain the original descriptor, userdata and subscription type.
            assertThat(fs.poll(write)).isEqualTo(write.toEvent(errno = BADF))
        }
    }

    @Test
    fun unavailable_input_should_let_the_timer_expire() {
        fileSystem { Again("No input").left() }.use { fs ->
            // A temporary lack of data produces no descriptor event.
            assertThat(fs.poll()).isEqualTo(timer.toEvent())
        }
    }

    private fun fileSystem(poll: () -> Either<NonblockingPollError, StdioPollEvent>): FileSystem {
        val source = object : StdioSource by input {
            override fun pollNonblocking() = poll()
        }
        return DefaultTestFileSystem<FileSystemEngineConfig> {
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Inactive
            stdio { stdinProvider = StdioSource.Provider { source } }
        }
    }

    // The zero timeout keeps a missing descriptor event from blocking the test.
    private fun FileSystem.poll(subscription: FileDescriptorSubscription = read): Event =
        execute(Poll, Poll(listOf(subscription, timer))).getOrElse { fail("Poll failed: $it") }.single()

    private fun FileSystem.assertStdinContent(expected: ByteArray) {
        val buffer = FileSystemByteBuffer(ByteArray(expected.size))
        val result = execute(ReadFd, ReadFd(WASI_STDIN_FD, listOf(buffer)))
        assertThat(result).isEqualTo(expected.size.toULong().right())
        assertThat(buffer.array).isEqualTo(expected)
    }
}
