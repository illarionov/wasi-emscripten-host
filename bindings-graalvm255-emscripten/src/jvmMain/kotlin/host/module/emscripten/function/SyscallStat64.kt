/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.module.emscripten.function

import at.released.weh.bindings.graalvm255.ext.getArgAsWasmPtr
import at.released.weh.emcripten.runtime.function.SyscallStatLstat64FunctionHandle
import at.released.weh.wasm.core.memory.Memory
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class SyscallStat64(
    private val handle: SyscallStatLstat64FunctionHandle,
    private val memory: Memory,
) : ProxyExecutable {

    override fun execute(vararg args: Value) = handle.execute(
        memory = memory,
        pathnamePtr = args.getArgAsWasmPtr(0),
        dstAddr = args.getArgAsWasmPtr(1),
    )
}
