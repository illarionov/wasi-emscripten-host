/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.function

import at.released.weh.emcripten.runtime.function.SetitimerJsFunctionHandle
import at.released.weh.host.EmbedderHost
import io.heapy.kwasm.CallerAwareHostFunction
import io.heapy.kwasm.HostCallContext
import io.heapy.kwasm.Value
import io.heapy.kwasm.asF64
import io.heapy.kwasm.asI32

internal class SetitimerJs(
    host: EmbedderHost,
) : CallerAwareHostFunction {
    private val handle = SetitimerJsFunctionHandle(host)

    override suspend fun call(
        context: HostCallContext,
        args: List<Value>,
    ): List<Value> {
        val result: Int = handle.execute(args[0].asI32(), args[1].asF64())
        return listOf(Value.I32(result))
    }
}
