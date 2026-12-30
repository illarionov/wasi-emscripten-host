/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.PollError
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.internal.op.poll.PollHelper
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.op.poll.Event
import at.released.weh.filesystem.op.poll.Poll
import at.released.weh.filesystem.op.poll.Subscription
import at.released.weh.filesystem.windows.fdresource.WindowsFileSystemState
import at.released.weh.host.clock.Clock
import at.released.weh.host.clock.MonotonicClock
import kotlinx.atomicfu.locks.withLock
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.EINTR
import platform.posix.EINVAL
import platform.posix.ENOTSUP
import platform.posix.errno
import platform.posix.timespec
import platform.posix.nanosleep as posixNanosleep

internal class WindowsPoll(
    private val fsState: WindowsFileSystemState,
    realtimeClock: Clock,
    monotonicClock: MonotonicClock,
) : FileSystemOperationHandler<Poll, PollError, List<Event>> {
    private val pollHelper = PollHelper(
        fdsResourceProvider = { fsState.get(it) },
        monotonicClock = monotonicClock,
        realtimeClock = realtimeClock,
        nanosleep = ::nanosleep,
    )

    override fun invoke(input: Poll): Either<PollError, List<Event>> = either {
        val subscriptionGroups = fsState.fdsLock.withLock {
            pollHelper.groupSubscriptions(input.subscriptions)
        }
        if (subscriptionGroups.events.isNotEmpty()) {
            return subscriptionGroups.events.right()
        }

        return if (subscriptionGroups.fdsToBlock.isEmpty() && subscriptionGroups.clockSubscriptions.isEmpty()) {
            InvalidArgument("Subscription list is empty").left()
        } else if (subscriptionGroups.fdsToBlock.isEmpty()) {
            pollHelper.waitNearestTimer(subscriptionGroups.clockSubscriptions)
        } else {
            pollHelper.pollSubscriptions(subscriptionGroups.fdsToBlock, subscriptionGroups.clockSubscriptions)
        }
    }
}

@Suppress("MagicNumber", "UnusedParameter")
private fun nanosleep(
    clock: Subscription.SubscriptionClockId,
    timeoutNs: Long,
): Either<FileSystemErrno, Unit> {
    return if (timeoutNs >= 0L) {
        memScoped {
            // MinGW's clock_nanosleep rejects CLOCK_MONOTONIC. PollHelper has already computed
            // the time left to wait, so nanosleep can use that delay for either clock.
            // MinGW truncates nanosleep delays to whole milliseconds. Round up to avoid shortening the wait.
            val milliseconds = if (timeoutNs == 0L) 0L else (timeoutNs - 1) / 1_000_000 + 1
            val timespec: timespec = alloc<timespec>().apply {
                tv_sec = milliseconds / 1_000
                tv_nsec = (milliseconds % 1_000 * 1_000_000).toInt()
            }
            val result = if (posixNanosleep(timespec.ptr, null) == 0) 0 else errno
            when (result) {
                0 -> Unit.right()
                EINTR -> FileSystemErrno.INTR.left()
                EINVAL -> FileSystemErrno.INVAL.left()
                ENOTSUP -> FileSystemErrno.NOTSUP.left()
                else -> FileSystemErrno.INVAL.left()
            }
        }
    } else {
        FileSystemErrno.INVAL.left()
    }
}
