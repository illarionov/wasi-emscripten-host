/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.endive.host.module.emscripten.function

import at.released.weh.bindings.endive.ext.asWasmAddr
import at.released.weh.emcripten.runtime.export.stack.EmscriptenStack
import at.released.weh.emcripten.runtime.function.HandleStackOverflowFunctionHandle
import at.released.weh.host.EmbedderHost
import run.endive.runtime.Instance
import run.endive.runtime.WasmFunctionHandle

internal class HandleStackOverflow(
    host: EmbedderHost,
    private val stackBindingsRef: () -> EmscriptenStack,
) : WasmFunctionHandle {
    private val handle = HandleStackOverflowFunctionHandle(host)

    override fun apply(instance: Instance, vararg args: Long): LongArray {
        handle.execute(stackBindingsRef(), args[0].asWasmAddr())
    }
}
