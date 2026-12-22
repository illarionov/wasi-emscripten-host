/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MagicNumber")

package at.released.weh.wasi.preview1.ext

import at.released.weh.filesystem.op.poll.FileDescriptorEventType
import at.released.weh.filesystem.op.poll.Subscription.ClockSubscription
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionClockId
import at.released.weh.filesystem.op.poll.Subscription.SubscriptionTimeout
import at.released.weh.wasi.preview1.type.Clockid
import at.released.weh.wasi.preview1.type.Eventtype
import at.released.weh.wasi.preview1.type.SubclockflagsFlag.SUBSCRIPTION_CLOCK_ABSTIME
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.ReadOnlyMemory
import kotlin.experimental.and
import at.released.weh.filesystem.op.poll.Subscription as FileSystemSubscription

internal object SubscriptionMapper {
    internal const val SUBSCRIPTION_SIZE = 48

    internal fun readFileSystemSubscriptions(
        memory: ReadOnlyMemory,
        address: WasmPtr,
        count: Int,
    ): List<FileSystemSubscription> = buildList {
        // The guest supplies count. Avoid allocating the full list before reading the first subscription.
        repeat(count) { index ->
            add(readSubscription(memory, address + index * SUBSCRIPTION_SIZE))
        }
    }

    private fun readSubscription(memory: ReadOnlyMemory, base: WasmPtr): FileSystemSubscription {
        val userdata = memory.readI64(base)
        return when (val tag = Eventtype.fromCode(memory.readI8(base + 8).toInt()) ?: error("Incorrect Eventtype")) {
            Eventtype.CLOCK -> {
                val clockId = Clockid.fromCode(memory.readI32(base + 16)) ?: error("Incorrect clockId")
                val timeout = memory.readI64(base + 24)
                val precision = memory.readI64(base + 32)
                val flags = memory.readI16(base + 40)
                ClockSubscription(
                    userdata = userdata,
                    clock = clockId.toSubscriptionClockId(),
                    timeout = if (flags and SUBSCRIPTION_CLOCK_ABSTIME == SUBSCRIPTION_CLOCK_ABSTIME) {
                        SubscriptionTimeout.Absolute(timeout, precision)
                    } else {
                        SubscriptionTimeout.Relative(timeout, precision)
                    },
                )
            }

            Eventtype.FD_READ, Eventtype.FD_WRITE -> FileDescriptorSubscription(
                userdata = userdata,
                fileDescriptor = memory.readI32(base + 16),
                type = if (tag == Eventtype.FD_READ) FileDescriptorEventType.READ else FileDescriptorEventType.WRITE,
            )
        }
    }

    private fun Clockid.toSubscriptionClockId(): SubscriptionClockId = when (this) {
        Clockid.REALTIME -> SubscriptionClockId.REALTIME
        Clockid.MONOTONIC -> SubscriptionClockId.MONOTONIC
        Clockid.PROCESS_CPUTIME_ID -> SubscriptionClockId.PROCESS_CPUTIME_ID
        Clockid.THREAD_CPUTIME_ID -> SubscriptionClockId.THREAD_CPUTIME_ID
    }
}
