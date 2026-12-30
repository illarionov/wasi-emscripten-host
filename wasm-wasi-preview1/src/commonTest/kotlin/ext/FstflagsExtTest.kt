/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import arrow.core.getOrElse
import arrow.core.left
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isEqualToWithGivenProperties
import assertk.tableOf
import at.released.weh.host.clock.Clock
import at.released.weh.wasi.preview1.type.Errno
import at.released.weh.wasi.preview1.type.FstflagsFlag.ATIM
import at.released.weh.wasi.preview1.type.FstflagsFlag.ATIM_NOW
import at.released.weh.wasi.preview1.type.FstflagsFlag.MTIM
import at.released.weh.wasi.preview1.type.FstflagsFlag.MTIM_NOW
import kotlin.experimental.or
import kotlin.test.Test
import kotlin.test.fail

class FstflagsExtTest {
    private val clock = object : Clock {
        override fun getCurrentTimeEpochNanoseconds(): Long = 100L
        override fun getResolutionNanoseconds(): Long = 1
    }

    @Test
    fun getRequestedAtimeMtime_success_case() {
        tableOf("atime", "mtime", "fstflags", "expectedAmtime")
            .row(1L, 5L, 0.toShort(), AtimeMtimeRequest(null, null))
            .row(1L, 5L, ATIM or MTIM, AtimeMtimeRequest(1L, 5L))
            .row(1L, 5L, ATIM_NOW or MTIM_NOW, AtimeMtimeRequest(100L, 100L))
            .row(Long.MAX_VALUE, Long.MAX_VALUE, ATIM or MTIM, AtimeMtimeRequest(Long.MAX_VALUE, Long.MAX_VALUE))
            // The arguments are unused when the flags request the current time or leave a field unchanged.
            .row(Long.MIN_VALUE, -1L, ATIM_NOW, AtimeMtimeRequest(100L, null))
            .row(-1L, Long.MIN_VALUE, MTIM_NOW, AtimeMtimeRequest(null, 100L))
            .forAll { atime, mtime, fstFlags, expectedamtime ->
                val result = getRequestedAtimeMtime(clock, atime, mtime, fstFlags).getOrElse { fail("Unexpected $it") }
                assertThat(result)
                    .isEqualToWithGivenProperties(
                        expectedamtime,
                        AtimeMtimeRequest::atimeNanoseconds,
                        AtimeMtimeRequest::mtimeNanoseconds,
                    )
            }
    }

    @Test
    fun explicit_timestamps_outside_the_signed_range_should_return_overflow() {
        tableOf("atime", "mtime", "fstflags")
            .row(Long.MIN_VALUE, 0L, ATIM)
            .row(0L, Long.MIN_VALUE, MTIM)
            .row(-1L, 0L, ATIM or MTIM_NOW)
            .row(0L, -1L, ATIM_NOW or MTIM)
            .forAll { atime, mtime, fstflags ->
                assertThat(getRequestedAtimeMtime(clock, atime, mtime, fstflags)).isEqualTo(Errno.OVERFLOW.left())
            }
    }
}
