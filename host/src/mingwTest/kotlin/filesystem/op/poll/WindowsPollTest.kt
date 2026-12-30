/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.poll

import arrow.core.left
import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDIN_FD
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.READ
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.MONOTONIC
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Absolute
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Relative
import at.released.weh.filesystem.stdio.StdioSource
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.host.windows.clock.WindowsMonotonicClock
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class WindowsPollTest {
    @Test
    fun an_absolute_monotonic_timer_should_expire_while_waiting_for_input() {
        val input = object : StdioSource by TestSourceProvider().source {
            override fun pollNonblocking() = Again("No input").left()
        }
        DefaultTestFileSystem<Nothing> {
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Inactive
            stdio { stdinProvider = StdioSource.Provider { input } }
        }.use { fs ->
            val deadline = WindowsMonotonicClock.getTimeMarkNanoseconds() + 10.milliseconds.inWholeNanoseconds
            val timer = ClockSubscription(userdata = 1, clock = MONOTONIC, timeout = Absolute(deadline, 0))
            val fallback = ClockSubscription(
                userdata = 2,
                clock = MONOTONIC,
                timeout = Relative(1.seconds.inWholeNanoseconds, 0),
            )
            val inputRead = FileDescriptorSubscription(userdata = 3, fileDescriptor = WASI_STDIN_FD, type = READ)

            // While stdin is unavailable, the first deadline determines the event.
            val result = fs.execute(Poll, Poll(listOf(inputRead, timer, fallback)))
            assertThat(result).isEqualTo(listOf(timer.toEvent()).right())
        }
    }
}
