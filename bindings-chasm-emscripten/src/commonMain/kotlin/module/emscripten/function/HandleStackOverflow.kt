/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.module.emscripten.function

import at.released.weh.bindings.chasm.ext.asWasmAddr
import at.released.weh.bindings.chasm.module.emscripten.HostFunctionProvider
import at.released.weh.emcripten.runtime.export.stack.EmscriptenStack
import at.released.weh.emcripten.runtime.function.HandleStackOverflowFunctionHandle
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readI32

internal class HandleStackOverflow(
    host: EmbedderHost,
    private val stackBindingsRef: () -> EmscriptenStack,
) : HostFunctionProvider {
    private val handle = HandleStackOverflowFunctionHandle(host)
    override val function: HostFunction = HostFunction { args, _ ->
        handle.execute(stackBindingsRef(), args.readI32(0).asWasmAddr())
    }
}
