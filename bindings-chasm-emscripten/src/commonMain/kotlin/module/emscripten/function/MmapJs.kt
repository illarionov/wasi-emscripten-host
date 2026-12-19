/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.module.emscripten.function

import at.released.weh.bindings.chasm.ext.asWasmAddr
import at.released.weh.bindings.chasm.module.emscripten.HostFunctionProvider
import at.released.weh.emcripten.runtime.function.MmapJsFunctionHandle
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.readI64
import io.github.charlietap.chasm.host.writeI32

internal class MmapJs(
    host: EmbedderHost,
) : HostFunctionProvider {
    private val handle = MmapJsFunctionHandle(host)
    override val function: HostFunction = HostFunction { args, results ->
        @Suppress("MagicNumber")
        val result: Int = handle.execute(
            args.readI32(0),
            args.readI32(1),
            args.readI32(2),
            args.readI32(3),
            args.readI64(4),
            args.readI32(5).asWasmAddr(),
            args.readI32(6).asWasmAddr(),
        )
        results.writeI32(0, result)
    }
}
