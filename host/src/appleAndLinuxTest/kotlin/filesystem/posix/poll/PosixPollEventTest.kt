/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.poll

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import assertk.tableOf
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.READ
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.WRITE
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.MONOTONIC
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Relative
import at.released.weh.filesystem.op.poll.toEvent
import platform.posix.POLLERR
import platform.posix.POLLHUP
import platform.posix.POLLIN
import platform.posix.POLLNVAL
import platform.posix.POLLOUT
import kotlin.test.Test
import kotlin.test.fail

class PosixPollEventTest {
    private val read = FileDescriptorSubscription(userdata = 17, fileDescriptor = 0, type = READ)
    private val write = FileDescriptorSubscription(userdata = 23, fileDescriptor = 1, type = WRITE)

    @Test
    fun read_readiness_with_zero_available_bytes_should_not_imply_hangup() {
        val event = read.toPollEvent(POLLIN) { 0L }
        assertThat(event).isEqualTo(read.toEvent())
    }

    @Test
    fun readable_data_should_survive_a_simultaneous_hangup() {
        // A closed writer can leave unread bytes in the pipe.
        val event = read.toPollEvent(POLLIN or POLLHUP) { 3L }
        assertThat(event).isEqualTo(read.toEvent(bytesAvailable = 3, isHangup = true))
    }

    @Test
    fun poll_should_report_descriptor_errors_and_hangup_independently() {
        tableOf("flags", "expected")
            .row(POLLOUT, write.toEvent())
            .row(POLLHUP, write.toEvent(isHangup = true))
            .row(POLLNVAL, write.toEvent(errno = BADF))
            .row(POLLERR, write.toEvent(errno = IO))
            .row(POLLOUT or POLLERR, write.toEvent(errno = IO))
            .row(POLLERR or POLLHUP, write.toEvent(errno = IO, isHangup = true))
            .forAll { flags, expected ->
                val event = write.toPollEvent(flags) { fail("Unexpected byte count query for a write") }
                assertThat(event).isEqualTo(expected)
            }
    }

    @Test
    fun timer_descriptor_errors_should_not_signal_expiration() {
        val timer = ClockSubscription(userdata = 42, clock = MONOTONIC, timeout = Relative(1, 0))
        tableOf("flags", "expected")
            .row(POLLIN, timer.toEvent())
            .row(POLLERR, timer.toEvent(errno = IO))
            .row(POLLNVAL, timer.toEvent(errno = BADF))
            .row(POLLHUP, timer.toEvent(errno = IO))
            .forAll { flags, expected ->
                val event = timer.toPollEvent(flags) { fail("Unexpected byte count query for a timer") }
                assertThat(event).isEqualTo(expected)
            }
    }

    @Test
    fun unrelated_flags_should_not_signal_readiness_or_hangup() {
        val event = read.toPollEvent(POLLOUT) { fail("No read readiness") }
        assertThat(event).isNull()
    }
}
