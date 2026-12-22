/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.emcripten.runtime.function

import at.released.weh.emcripten.runtime.EmscriptenHostFunction.TZSET_JS
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

public class TzsetJsFunctionHandle(
    host: EmbedderHost,
) : EmscriptenHostFunctionHandle(TZSET_JS, host) {
    public fun execute(
        memory: Memory,
        @IntWasmPtr(Int::class) timezone: WasmPtr,
        @IntWasmPtr(Int::class) daylight: WasmPtr,
        @IntWasmPtr(Byte::class) stdName: WasmPtr,
        @IntWasmPtr(Byte::class) dstName: WasmPtr,
    ) {
        val tzInfo = host.timeZoneInfoProvider.getTimeZoneInfo()
        with(memory) {
            writeI32(timezone, tzInfo.timeZone.toInt())
            writeI32(daylight, tzInfo.daylight)

            writeTruncatedString(stdName, tzInfo.stdName)
            writeTruncatedString(dstName, tzInfo.dstName)
        }
    }

    private fun Memory.writeTruncatedString(address: WasmPtr, value: String) {
        val encoded = value.encodeToByteArray()
        val length = minOf(encoded.size, TZ_NAME_MAX_SIZE - 1)
        write(address, encoded, size = length)
        writeI8(address + length, 0)
    }

    private companion object {
        private const val TZ_NAME_MAX_SIZE = 17
    }
}
