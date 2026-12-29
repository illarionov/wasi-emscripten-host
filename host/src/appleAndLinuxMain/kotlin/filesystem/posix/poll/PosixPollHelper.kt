/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.poll

import arrow.core.Either
import arrow.core.EitherNel
import arrow.core.identity
import arrow.core.mapOrAccumulate
import arrow.core.right
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.CloseError
import at.released.weh.filesystem.error.PollError
import at.released.weh.filesystem.internal.fdresource.FdResource
import at.released.weh.filesystem.internal.op.poll.POLL_PERIOD_NS
import at.released.weh.filesystem.internal.op.poll.PollWait
import at.released.weh.filesystem.internal.op.poll.failedPollWait
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.INTR
import at.released.weh.filesystem.model.FileSystemErrno.INVAL
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.model.FileSystemErrno.SUCCESS
import at.released.weh.filesystem.op.poll.Event
import at.released.weh.filesystem.op.poll.FileDescriptorEventType
import at.released.weh.filesystem.op.poll.Subscription
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId.MONOTONIC
import at.released.weh.filesystem.op.poll.toEvent
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.nativefunc.nativeFdBytesAvailable
import at.released.weh.filesystem.posix.nativefunc.posixClose
import at.released.weh.host.clock.MonotonicClock
import kotlinx.cinterop.CArrayPointer
import kotlinx.cinterop.CValuesRef
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import platform.posix.EINTR
import platform.posix.POLLERR
import platform.posix.POLLHUP
import platform.posix.POLLIN
import platform.posix.POLLNVAL
import platform.posix.POLLOUT
import platform.posix.errno
import platform.posix.pollfd

internal expect fun nativePoll(fds: CValuesRef<pollfd>, nfds: Int, timeout: Int): Int

internal class PosixPollHelper(
    private val monotonicClock: MonotonicClock,
    private val nanosleep: (
        clock: Subscription.SubscriptionClockId,
        nanoseconds: Long,
    ) -> Either<FileSystemErrno, Unit>,
) {
    @Suppress("MagicNumber", "ReturnCount")
    internal fun pollSubscriptions(
        pollable: List<PollableSubscription>,
        nonPollable: List<NonPollableSubscription>,
        minTimeout: Pair<Long, ClockSubscription>?,
    ): Either<PollError, List<Event>> {
        val nonPollableEvents = nonPollable.collectEvents()
        if (nonPollableEvents.isNotEmpty()) {
            return nonPollableEvents.right()
        }

        val wait = PollWait(minTimeout?.first, monotonicClock)
        var remainingNs = wait.remainingNs()

        return memScoped {
            val pollFds = allocPollFds(pollable)
            while (remainingNs != 0L) {
                val timeoutNs = if (nonPollable.isEmpty()) {
                    remainingNs
                } else {
                    remainingNs?.coerceAtMost(POLL_PERIOD_NS) ?: POLL_PERIOD_NS
                }

                val pollResult = if (pollable.isNotEmpty()) {
                    val timeoutMs = timeoutNs?.let {
                        ((it - 1) / 1_000_000 + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    } ?: -1
                    nativePoll(pollFds, pollable.size, timeoutMs).also { result ->
                        if (result < 0) {
                            return failedPollWait(minTimeout?.second, if (errno == EINTR) INTR else INVAL)
                        }
                    }
                } else {
                    nanosleep(MONOTONIC, timeoutNs ?: POLL_PERIOD_NS)
                        .onLeft { error ->
                            return failedPollWait(minTimeout?.second, error)
                        }
                    0
                }
                val receivedEvents: List<Event> = readReceivedEvents(pollable, pollFds, pollResult)
                val totalEvents = receivedEvents + nonPollable.collectEvents()
                if (totalEvents.isNotEmpty()) {
                    return totalEvents.right()
                }
                remainingNs = wait.remainingNs()
            }

            listOf(checkNotNull(minTimeout).second.toEvent()).right()
        }
    }

    private fun readReceivedEvents(
        subscriptions: List<PollableSubscription>,
        pollFds: CArrayPointer<pollfd>,
        pollResult: Int,
    ): List<Event> {
        if (pollResult <= 0) {
            return emptyList()
        }
        return subscriptions.mapIndexedNotNull { index, entry ->
            entry.subscription.toPollEvent(pollFds[index].revents.toInt()) {
                // Some readable descriptors do not support FIONREAD. Keep the readiness event in that case.
                nativeFdBytesAvailable(entry.fd).getOrNull()?.coerceAtLeast(0)?.toLong() ?: 0L
            }
        }
    }

    private fun List<NonPollableSubscription>.collectEvents(): List<Event> = mapNotNull { (subscription, resource) ->
        resource.pollNonblocking(subscription).fold(
            ifLeft = { error ->
                when (error) {
                    is Again -> null
                    else -> subscription.toEvent(errno = error.errno)
                }
            },
            ifRight = ::identity,
        )
    }

    internal fun MemScope.allocPollFds(subscriptions: List<PollableSubscription>): CArrayPointer<pollfd> {
        return allocArray(subscriptions.size) { index ->
            val sub: PollableSubscription = subscriptions[index]
            fd = sub.fd.fd
            events = sub.subscription.pollEvents().toShort()
            revents = 0
        }
    }

    fun closeSubscriptions(
        subscriptions: List<PollableSubscription>,
    ): EitherNel<CloseError, Unit> = subscriptions
        .filter(PollableSubscription::needClose)
        .mapOrAccumulate { posixClose(it.fd).bind() }.map { }

    internal data class PollableSubscription(
        val fd: NativeFileFd,
        val needClose: Boolean,
        val subscription: Subscription,
    )

    internal data class NonPollableSubscription(
        val subscription: FileDescriptorSubscription,
        val resource: FdResource,
    )
}

private fun Subscription.pollEvents(): Int = when (this) {
    is ClockSubscription -> POLLIN
    is FileDescriptorSubscription -> when (type) {
        FileDescriptorEventType.READ -> POLLIN
        FileDescriptorEventType.WRITE -> POLLOUT
    }
}

/** Decodes a single poll result. A peer can hang up while buffered data is still readable. */
internal inline fun Subscription.toPollEvent(
    revents: Int,
    readBytesAvailable: () -> Long,
): Event? {
    val ready = revents and pollEvents() != 0
    val hangup = revents and POLLHUP != 0
    val error = when {
        revents and POLLNVAL != 0 -> BADF
        revents and POLLERR != 0 -> IO
        !ready && !hangup -> return null
        this is ClockSubscription && !ready -> IO
        else -> SUCCESS
    }
    return when (this) {
        is ClockSubscription -> toEvent(error)
        is FileDescriptorSubscription -> toEvent(
            errno = error,
            bytesAvailable = if (ready && type == FileDescriptorEventType.READ && error == SUCCESS) {
                readBytesAvailable()
            } else {
                0L
            },
            isHangup = hangup,
        )
    }
}
