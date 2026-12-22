/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MagicNumber")

package at.released.weh.emcripten.runtime.include

import at.released.weh.host.LocalTimeFormatter.StructTm
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

internal fun StructTm.writeTo(memory: Memory, address: WasmPtr): Unit = with(memory) {
    writeI32(address, tm_sec)
    writeI32(address + 4, tm_min)
    writeI32(address + 8, tm_hour)
    writeI32(address + 12, tm_mday)
    writeI32(address + 16, tm_mon)
    writeI32(address + 20, tm_year)
    writeI32(address + 24, tm_wday)
    writeI32(address + 28, tm_yday)
    writeI32(address + 32, tm_isdst)
    writeI32(address + 36, tm_gmtoff.toInt())
}
