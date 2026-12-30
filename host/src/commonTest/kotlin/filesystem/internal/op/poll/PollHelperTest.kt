/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.poll

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import assertk.all
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.prop
import assertk.tableOf
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.NonblockingPollError
import at.released.weh.filesystem.internal.fdresource.FdResource
import at.released.weh.filesystem.internal.fdresource.StdioFileFdResource.Companion.toFileDescriptorMap
import at.released.weh.filesystem.model.FileSystemErrno.INTR
import at.released.weh.filesystem.model.FileSystemErrno.SUCCESS
import at.released.weh.filesystem.op.poll.Event.ClockEvent
import at.released.weh.filesystem.op.poll.Event.FileDescriptorEvent
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.READ
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.MONOTONIC
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.REALTIME
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Absolute
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout.Relative
import at.released.weh.filesystem.op.poll.toEvent
import at.released.weh.filesystem.test.fixtures.stdio.TestStandardInputOutput
import at.released.weh.host.clock.Clock
import at.released.weh.host.clock.MonotonicClock
import kotlin.test.Test
import kotlin.test.fail

class PollHelperTest {
    private val read = FileDescriptorSubscription(userdata = 17, fileDescriptor = 0, type = READ)

    @Test
    fun poll_without_timer_waits_for_readiness() {
        val sleeps = mutableListOf<Long>()
        val resource = pollableResource {
            if (sleeps.size == 2) read.toEvent(bytesAvailable = 1).right() else Again("Not ready").left()
        }
        // A positive clock reading used to overflow when added to the unbounded timeout sentinel.
        val clock = TestClock(now = 1)
        val helper = PollHelper({ resource }, clock, clock) { _, timeout ->
            check(sleeps.size < 2) { "Poll slept after the descriptor was ready" }
            sleeps.add(timeout)
            Unit.right()
        }

        val events = helper.pollSubscriptions(listOf(read to resource), emptyList())
            .getOrElse { fail("$it") }

        // An unbounded wait can poll more than once before receiving a descriptor event.
        assertThat(sleeps).containsExactly(POLL_PERIOD_NS, POLL_PERIOD_NS)
        assertThat(events.single()).isInstanceOf<FileDescriptorEvent>().all {
            prop(FileDescriptorEvent::userdata).isEqualTo(read.userdata)
            prop(FileDescriptorEvent::errno).isEqualTo(SUCCESS)
        }
    }

    @Test
    fun finite_wait_uses_elapsed_time_across_clock_rollover() {
        val clock = TestClock(now = Long.MAX_VALUE - 1)
        val sleeps = mutableListOf<Long>()
        val resource = pollableResource { Again("Not ready").left() }
        val timer = ClockSubscription(
            userdata = 23,
            clock = MONOTONIC,
            timeout = Relative(POLL_PERIOD_NS + 7, 0),
        )
        val helper = PollHelper({ resource }, clock, clock) { _, timeout ->
            check(sleeps.size < 2) { "Poll slept after the timer expired" }
            sleeps.add(timeout)
            // The first simulated sleep crosses Long.MAX_VALUE.
            clock.now += timeout
            Unit.right()
        }

        val events = helper.pollSubscriptions(listOf(read to resource), listOf(timer)).getOrElse { fail("$it") }

        // The second sleep uses only the time remaining on the timer.
        assertThat(sleeps).containsExactly(POLL_PERIOD_NS, 7L)
        assertThat(events.single()).isInstanceOf<ClockEvent>().all {
            prop(ClockEvent::userdata).isEqualTo(timer.userdata)
            prop(ClockEvent::errno).isEqualTo(SUCCESS)
        }
    }

    @Test
    fun absolute_timers_should_sleep_only_for_the_remaining_duration() {
        tableOf("clock", "deadline")
            .row(REALTIME, 1_007L)
            .row(MONOTONIC, 107L)
            .forAll { clock, deadline ->
                val timer = ClockSubscription(userdata = 23, clock = clock, timeout = Absolute(deadline, 0))
                val relative = ClockSubscription(userdata = 24, clock = MONOTONIC, timeout = Relative(10, 0))
                val sleeps = mutableListOf<Pair<SubscriptionClockId, Long>>()
                val helper = PollHelper({ null }, TestClock(100), TestClock(1_000)) { id, timeout ->
                    sleeps.add(id to timeout)
                    Unit.right()
                }

                val groups = helper.groupSubscriptions(listOf(relative, timer))
                assertThat(groups.events).containsExactly()

                // The absolute deadline is closer than the relative timer on either clock.
                assertThat(helper.waitNearestTimer(groups.clockSubscriptions))
                    .isEqualTo(listOf(timer.toEvent()).right())
                assertThat(sleeps).containsExactly(clock to 7L)
            }
    }

    @Test
    fun an_absolute_deadline_should_bound_the_wait_for_input() {
        val clock = TestClock(100)
        val resource = pollableResource { Again("Not ready").left() }
        val timer = ClockSubscription(userdata = 23, clock = REALTIME, timeout = Absolute(1_007, 0))
        val helper = PollHelper({ resource }, clock, TestClock(1_000)) { id, timeout ->
            assertThat(id).isEqualTo(MONOTONIC)
            assertThat(timeout).isEqualTo(7L)
            clock.now += timeout
            Unit.right()
        }

        val groups = helper.groupSubscriptions(listOf(read, timer))
        assertThat(groups.events).containsExactly()
        assertThat(helper.pollSubscriptions(groups.fdsToBlock, groups.clockSubscriptions))
            .isEqualTo(listOf(timer.toEvent()).right())
    }

    @Test
    fun interrupted_wait_reports_the_sleep_error() {
        val resource = pollableResource { fail("Poll checked readiness after an interrupted sleep") }
        val timer = ClockSubscription(
            userdata = 23,
            clock = MONOTONIC,
            timeout = Relative(10, 0),
        )
        val clock = TestClock(now = 1)
        val helper = PollHelper({ resource }, clock, clock) { _, _ -> INTR.left() }

        // A descriptor-only wait reports interruption as an operation error.
        val error = helper.pollSubscriptions(listOf(read to resource), emptyList()).leftOrNull()
        assertThat(error?.errno).isEqualTo(INTR)

        // With a timer subscription the same interruption is reported on its event.
        val events = helper.pollSubscriptions(listOf(read to resource), listOf(timer)).getOrElse { fail("$it") }
        assertThat(events.single()).isInstanceOf<ClockEvent>().all {
            prop(ClockEvent::userdata).isEqualTo(timer.userdata)
            prop(ClockEvent::errno).isEqualTo(INTR)
        }
    }

    private fun pollableResource(poll: () -> Either<NonblockingPollError, FileDescriptorEvent>): FdResource {
        val resource = TestStandardInputOutput().toFileDescriptorMap().getValue(read.fileDescriptor)
        return object : FdResource by resource {
            override fun pollNonblocking(subscription: FileDescriptorSubscription) = poll()
        }
    }

    private class TestClock(var now: Long) : MonotonicClock, Clock {
        override fun getCurrentTimeEpochNanoseconds(): Long = now
        override fun getTimeMarkNanoseconds(): Long = now
        override fun getResolutionNanoseconds(): Long = 1L
    }
}
