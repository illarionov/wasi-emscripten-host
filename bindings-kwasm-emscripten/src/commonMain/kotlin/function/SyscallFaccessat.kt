/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.function

import at.released.weh.bindings.kwasm.memory.KwasmMemoryProvider
import at.released.weh.emcripten.runtime.function.SyscallFaccessatFunctionHandle
import at.released.weh.host.EmbedderHost
import io.heapy.kwasm.CallerAwareHostFunction
import io.heapy.kwasm.HostCallContext
import io.heapy.kwasm.Value
import io.heapy.kwasm.asI32

internal class SyscallFaccessat(
    host: EmbedderHost,
    private val memoryProvider: KwasmMemoryProvider,
) : CallerAwareHostFunction {
    private val handle = SyscallFaccessatFunctionHandle(host)

    override suspend fun call(
        context: HostCallContext,
        args: List<Value>,
    ): List<Value> {
        val memory = memoryProvider(context.caller)
        val result: Int = handle.execute(
            memory,
            args[0].asI32(),
            args[1].asI32(),
            args[2].asI32(),
            args[3].asI32(),
        )
        return listOf(Value.I32(result))
    }
}
