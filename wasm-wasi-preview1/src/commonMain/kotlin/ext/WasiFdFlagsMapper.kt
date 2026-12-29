/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import at.released.weh.wasi.preview1.type.Fdflags
import at.released.weh.wasi.preview1.type.FdflagsFlag
import kotlin.experimental.and
import kotlin.experimental.or
import at.released.weh.filesystem.model.FdFlag as FsFdFlag
import at.released.weh.filesystem.model.FdflagsType as FsFdflagsType
import at.released.weh.wasi.preview1.type.FdflagsType as WasiFdflagsType

internal object WasiFdFlagsMapper {
    private val flagMappings = arrayOf(
        FdflagsFlag.APPEND to FsFdFlag.FD_APPEND,
        FdflagsFlag.DSYNC to FsFdFlag.FD_DSYNC,
        FdflagsFlag.NONBLOCK to FsFdFlag.FD_NONBLOCK,
        FdflagsFlag.RSYNC to FsFdFlag.FD_RSYNC,
        FdflagsFlag.SYNC to FsFdFlag.FD_SYNC,
    )

    private val knownFlags = flagMappings.fold(0.toShort()) { mask, (wasi, _) -> mask or wasi }

    fun hasUnknownFlags(@WasiFdflagsType flags: Fdflags): Boolean = flags and knownFlags != flags

    @FsFdflagsType
    fun getFsFlags(@WasiFdflagsType flags: Fdflags): Int =
        flagMappings.fold(0) { result, (wasi, fs) ->
            if (flags and wasi == wasi) result or fs else result
        }

    @WasiFdflagsType
    fun getWasiFlags(@FsFdflagsType flags: Int): Fdflags =
        flagMappings.fold(0.toShort()) { result, (wasi, fs) ->
            if (flags and fs == fs) result or wasi else result
        }
}
