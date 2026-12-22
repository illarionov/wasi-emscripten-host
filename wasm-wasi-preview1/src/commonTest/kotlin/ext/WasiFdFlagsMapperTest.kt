/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FdFlag
import at.released.weh.wasi.preview1.type.FdflagsFlag
import kotlin.experimental.or
import kotlin.test.Test

class WasiFdFlagsMapperTest {
    @Test
    fun mapsEachFlagInBothDirections() {
        val mappings = listOf(
            FdflagsFlag.APPEND to FdFlag.FD_APPEND,
            FdflagsFlag.DSYNC to FdFlag.FD_DSYNC,
            FdflagsFlag.NONBLOCK to FdFlag.FD_NONBLOCK,
            FdflagsFlag.RSYNC to FdFlag.FD_RSYNC,
            FdflagsFlag.SYNC to FdFlag.FD_SYNC,
        )

        for ((wasi, host) in mappings) {
            val decoded = WasiFdFlagsMapper.getFsFlags(wasi)
            val encoded = WasiFdFlagsMapper.getWasiFlags(host)

            assertThat(decoded).isEqualTo(host)
            assertThat(encoded).isEqualTo(wasi)
        }
    }

    @Test
    fun combinesFlagsWithoutMixingSyncAndRsync() {
        val wasiFlags = FdflagsFlag.APPEND or FdflagsFlag.NONBLOCK or FdflagsFlag.RSYNC
        val fsFlags = FdFlag.FD_APPEND or FdFlag.FD_NONBLOCK or FdFlag.FD_RSYNC

        val decoded = WasiFdFlagsMapper.getFsFlags(wasiFlags)
        val encoded = WasiFdFlagsMapper.getWasiFlags(fsFlags)

        assertThat(decoded).isEqualTo(fsFlags)
        assertThat(encoded).isEqualTo(wasiFlags)
    }
}
