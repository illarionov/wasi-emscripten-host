/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MemberNameEqualsClassName")

package at.released.weh.bindings.endive.host.module.emscripten.function

import at.released.weh.bindings.endive.ext.asWasmAddr
import at.released.weh.bindings.endive.memory.EndiveMemoryProvider
import at.released.weh.emcripten.runtime.function.SyscallFstat64FunctionHandle
import at.released.weh.host.EmbedderHost
import run.endive.runtime.Instance
import run.endive.runtime.WasmFunctionHandle

internal class SyscallFstat64(
    host: EmbedderHost,
    private val memoryProvider: EndiveMemoryProvider,
) : WasmFunctionHandle {
    private val handle = SyscallFstat64FunctionHandle(host)

    override fun apply(instance: Instance, vararg args: Long): LongArray {
        val result: Int = handle.execute(
            memoryProvider.get(instance),
            args[0].toInt(),
            args[1].asWasmAddr(),
        )
        return LongArray(1) { result.toLong() }
    }
}
