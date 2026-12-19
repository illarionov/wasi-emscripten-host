/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.module.emscripten.function

import at.released.weh.bindings.chasm.ext.asWasmAddr
import at.released.weh.bindings.chasm.memory.ChasmMemoryProvider
import at.released.weh.bindings.chasm.module.emscripten.HostFunctionProvider
import at.released.weh.emcripten.runtime.function.AssertFailFunctionHandle
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readI32

internal class AssertFail(
    host: EmbedderHost,
    private val memoryProvider: ChasmMemoryProvider,
) : HostFunctionProvider {
    private val handle = AssertFailFunctionHandle(host)
    override val function: HostFunction = HostFunction { args, _ ->
        val memory = memoryProvider.forCaller()
        handle.execute(
            memory = memory,
            condition = args.readI32(0).asWasmAddr(),
            filename = args.readI32(1).asWasmAddr(),
            line = args.readI32(2),
            func = args.readI32(3).asWasmAddr(),
        )
    }
}
