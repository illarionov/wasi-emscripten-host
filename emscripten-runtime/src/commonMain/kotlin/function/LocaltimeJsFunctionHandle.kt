/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.emcripten.runtime.function

import at.released.weh.emcripten.runtime.EmscriptenHostFunction.LOCALTIME_JS
import at.released.weh.emcripten.runtime.include.writeTo
import at.released.weh.host.EmbedderHost
import at.released.weh.host.LocalTimeFormatter.StructTm
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

public class LocaltimeJsFunctionHandle(
    host: EmbedderHost,
) : EmscriptenHostFunctionHandle(LOCALTIME_JS, host) {
    public fun execute(
        memory: Memory,
        timeSeconds: Long,
        @IntWasmPtr(StructTm::class) timePtr: WasmPtr,
    ) {
        val localTime = host.localTimeFormatter.format(timeSeconds)
        localTime.writeTo(memory, timePtr)
    }
}
