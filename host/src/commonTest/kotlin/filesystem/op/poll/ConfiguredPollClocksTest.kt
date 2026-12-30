/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.poll

import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.MONOTONIC
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.REALTIME
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Absolute
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Relative
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.host.clock.Clock
import at.released.weh.host.clock.MonotonicClock
import at.released.weh.test.ignore.annotations.IgnoreApple
import at.released.weh.test.ignore.annotations.IgnoreLinux
import kotlin.test.Test

class ConfiguredPollClocksTest {
    @Test
    @IgnoreApple // ApplePoll uses the platform clocks.
    @IgnoreLinux // timerfd uses the kernel clocks.
    fun expired_absolute_timers_should_use_the_configured_host_clocks() {
        var realtimeReads = 0
        var monotonicReads = 0
        val clock = object : Clock, MonotonicClock {
            override fun getCurrentTimeEpochNanoseconds(): Long {
                realtimeReads++
                return 1_000
            }

            override fun getTimeMarkNanoseconds(): Long {
                monotonicReads++
                return 100
            }

            override fun getResolutionNanoseconds(): Long = 1L
        }
        EmbedderHost {
            realTimeClock = clock
            monotonicClock = clock
            stdin = TestSourceProvider()
            fileSystem { currentWorkingDirectory = null }
        }.use { host ->
            // The relative timer keeps the test bounded if an absolute deadline is misinterpreted.
            val fallback = ClockSubscription(userdata = 0, clock = MONOTONIC, timeout = Relative(1, 0))
            listOf(
                ClockSubscription(userdata = 11, clock = REALTIME, timeout = Absolute(999, 0)),
                ClockSubscription(userdata = 12, clock = MONOTONIC, timeout = Absolute(99, 0)),
            ).forEach { timer ->
                val poll = Poll(listOf(timer, fallback))
                assertThat(host.fileSystem.execute(Poll, poll)).isEqualTo(listOf(timer.toEvent()).right())
            }
        }
        assertThat(realtimeReads).isEqualTo(1)
        assertThat(monotonicReads).isEqualTo(1)
    }
}
