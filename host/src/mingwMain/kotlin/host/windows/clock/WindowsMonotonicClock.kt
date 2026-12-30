/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.host.windows.clock

import at.released.weh.host.clock.MonotonicClock
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.windows.LARGE_INTEGER
import platform.windows.QueryPerformanceCounter
import platform.windows.QueryPerformanceFrequency

private const val NANOS_PER_SECOND = 1_000_000_000L

internal object WindowsMonotonicClock : MonotonicClock {
    private val frequency = getCounterFrequency()

    override fun getTimeMarkNanoseconds(): Long = memScoped {
        val counter: LARGE_INTEGER = alloc()
        check(QueryPerformanceCounter(counter.ptr) != 0) { "Cannot read performance counter" }
        performanceCounterToNanoseconds(counter.QuadPart, frequency)
    }

    override fun getResolutionNanoseconds(): Long = (NANOS_PER_SECOND / frequency).coerceAtLeast(1L)

    private fun getCounterFrequency(): Long = memScoped {
        val freq: LARGE_INTEGER = alloc()
        check(QueryPerformanceFrequency(freq.ptr) != 0 && freq.QuadPart > 0) {
            "Cannot read performance counter frequency"
        }
        freq.QuadPart
    }
}

internal fun performanceCounterToNanoseconds(ticks: Long, frequency: Long): Long {
    // Scale the remainder separately to avoid multiplying the full counter value by a billion.
    val seconds = ticks / frequency
    val fractionNs = (ticks % frequency).toDouble() / frequency * NANOS_PER_SECOND
    return seconds * NANOS_PER_SECOND + fractionNs.toLong()
}
