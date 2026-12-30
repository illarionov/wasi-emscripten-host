/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.poll

import arrow.core.Either
import arrow.core.identity
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.Interrupted
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NonblockingPollError
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.PollError
import at.released.weh.filesystem.internal.fdresource.FdResource
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.INTR
import at.released.weh.filesystem.model.FileSystemErrno.INVAL
import at.released.weh.filesystem.model.FileSystemErrno.NOTSUP
import at.released.weh.filesystem.model.FileSystemErrno.SUCCESS
import at.released.weh.filesystem.op.poll.Event
import at.released.weh.filesystem.op.poll.Subscription
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.MONOTONIC
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.REALTIME
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout
import at.released.weh.filesystem.op.poll.toEvent
import at.released.weh.host.clock.Clock
import at.released.weh.host.clock.MonotonicClock

internal const val POLL_PERIOD_NS = 100_000_000L

internal class PollHelper(
    private val fdsResourceProvider: (FileDescriptor) -> FdResource?,
    private val monotonicClock: MonotonicClock,
    private val realtimeClock: Clock,
    private val nanosleep: (
        clock: Subscription.SubscriptionClockId,
        nanoseconds: Long,
    ) -> Either<FileSystemErrno, Unit>,
) {
    internal fun groupSubscriptions(
        subscriptions: List<Subscription>,
    ): EventGroups {
        val fdsToBlock: MutableList<Pair<FileDescriptorSubscription, FdResource>> = ArrayList(subscriptions.size)
        val clockSubscriptions: MutableList<ClockSubscription> = ArrayList(1)
        val events: MutableList<Event> = ArrayList(subscriptions.size)

        subscriptions.forEach { subscription: Subscription ->
            when (subscription) {
                is ClockSubscription -> {
                    if (subscription.clock == REALTIME || subscription.clock == MONOTONIC) {
                        clockSubscriptions.add(subscription)
                    } else {
                        events.add(subscription.toEvent(INVAL))
                    }
                }

                is FileDescriptorSubscription -> {
                    val fd = fdsResourceProvider(subscription.fileDescriptor)
                    if (fd != null) {
                        fd.pollNonblocking(subscription).fold(
                            ifLeft = { error: NonblockingPollError ->
                                when (error) {
                                    is Again -> fdsToBlock.add(subscription to fd)
                                    else -> events.add(subscription.toEvent(error.errno))
                                }
                            },
                            ifRight = { event -> events.add(event) },
                        )
                    } else {
                        events.add(subscription.toEvent(errno = BADF))
                    }
                }
            }
        }
        return EventGroups(fdsToBlock, clockSubscriptions, events)
    }

    internal fun pollSubscriptions(
        fdsToWait: List<Pair<FileDescriptorSubscription, FdResource>>,
        clockSubscriptions: List<ClockSubscription>,
    ): Either<PollError, List<Event>> {
        val nearest = nearestTimer(clockSubscriptions)
        val minTimeoutSubscription = nearest?.second
        val wait = PollWait(nearest?.first, monotonicClock)
        var remainingNs = wait.remainingNs()
        while (remainingNs != 0L) {
            val timeout = remainingNs?.coerceAtMost(POLL_PERIOD_NS) ?: POLL_PERIOD_NS
            val error = nanosleep(MONOTONIC, timeout).leftOrNull()
            if (error != null) {
                return failedPollWait(minTimeoutSubscription, error)
            }

            val events = fdsToWait.mapNotNull { (subscription, resource) ->
                resource.pollNonblocking(subscription).fold(
                    ifLeft = { error ->
                        when (error) {
                            is Again -> null
                            else -> subscription.toEvent(error.errno)
                        }
                    },
                    ifRight = ::identity,
                )
            }

            if (events.isNotEmpty()) {
                return events.right()
            }
            remainingNs = wait.remainingNs()
        }

        return listOf(checkNotNull(minTimeoutSubscription).toEvent()).right()
    }

    internal fun waitNearestTimer(
        clockSubscriptions: List<ClockSubscription>,
    ): Either<PollError, List<Event>> {
        val (waitNs, subscription) = checkNotNull(nearestTimer(clockSubscriptions))
        val errno = if (waitNs == 0L) SUCCESS else nanosleep(subscription.clock, waitNs).fold(::identity) { SUCCESS }
        return listOf(subscription.toEvent(errno)).right()
    }

    private fun nearestTimer(subscriptions: List<ClockSubscription>): Pair<Long, ClockSubscription>? =
        getMinimalTimeoutOrNull(subscriptions, realtimeClock, monotonicClock)

    internal class EventGroups(
        val fdsToBlock: List<Pair<FileDescriptorSubscription, FdResource>>,
        val clockSubscriptions: List<ClockSubscription>,
        val events: List<Event>,
    )
}

internal class PollWait(
    private val timeoutNs: Long?,
    private val monotonicClock: MonotonicClock,
) {
    private val start = if (timeoutNs != null) monotonicClock.getTimeMarkNanoseconds() else 0L

    fun remainingNs(): Long? {
        val timeout = timeoutNs ?: return null

        // The difference stays valid across a clock rollover for intervals up to Long.MAX_VALUE.
        val elapsed = monotonicClock.getTimeMarkNanoseconds() - start

        return if (elapsed in 0..<timeout) {
            timeout - elapsed
        } else {
            0L
        }
    }
}

internal fun failedPollWait(
    timer: ClockSubscription?,
    errno: FileSystemErrno,
): Either<PollError, List<Event>> {
    if (timer != null) {
        return listOf(timer.toEvent(errno)).right()
    }
    return when (errno) {
        INTR -> Interrupted("Poll wait interrupted")
        NOTSUP -> NotSupported("Poll wait not supported")
        else -> InvalidArgument("Poll wait failed: $errno")
    }.left()
}

internal fun getMinimalTimeoutOrNull(
    subscriptions: List<ClockSubscription>,
    realtimeClock: Clock,
    monotonicClock: MonotonicClock,
): Pair<Long, ClockSubscription>? = subscriptions
    .map { it.getTimeoutNs(realtimeClock, monotonicClock) to it }
    .minByOrNull { it.first }

private fun ClockSubscription.getTimeoutNs(
    realtimeClock: Clock,
    monotonicClock: MonotonicClock,
): Long = when (timeout) {
    is SubscriptionTimeout.Absolute -> when (clock) {
        REALTIME -> realtimeDelayNs(timeout.timeoutNs.toULong(), realtimeClock.getCurrentTimeEpochNanoseconds())
        // Monotonic time marks can wrap. Subtraction preserves intervals up to Long.MAX_VALUE.
        MONOTONIC -> (timeout.timeoutNs - monotonicClock.getTimeMarkNanoseconds()).coerceAtLeast(0L)
        else -> Long.MAX_VALUE
    }

    is SubscriptionTimeout.Relative -> timeout.timeoutNs
}

private fun realtimeDelayNs(deadline: ULong, now: Long): Long {
    val maxDelay = Long.MAX_VALUE.toULong()
    if (now < 0) {
        // The unsigned deadline is after the epoch. Include the time left before the epoch.
        val timeToEpoch = 0UL - now.toULong()
        return (deadline.coerceAtMost(maxDelay) + timeToEpoch).coerceAtMost(maxDelay).toLong()
    }
    val currentTime = now.toULong()
    return (deadline.coerceAtLeast(currentTime) - currentTime).coerceAtMost(maxDelay).toLong()
}
