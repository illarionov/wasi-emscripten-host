/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MemberNameEqualsClassName")

package at.released.weh.bindings.chasm.module.emscripten.function

import at.released.weh.bindings.chasm.ext.asWasmAddr
import at.released.weh.bindings.chasm.memory.ChasmMemoryProvider
import at.released.weh.bindings.chasm.module.emscripten.HostFunctionProvider
import at.released.weh.emcripten.runtime.function.SyscallStatLstat64FunctionHandle
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.writeI32

internal fun syscallStat64(
    host: EmbedderHost,
    memoryProvider: ChasmMemoryProvider,
): HostFunctionProvider = SyscallStat64Lstat64(memoryProvider, SyscallStatLstat64FunctionHandle.syscallStat64(host))

internal fun syscallLstat64(
    host: EmbedderHost,
    memoryProvider: ChasmMemoryProvider,
): HostFunctionProvider = SyscallStat64Lstat64(memoryProvider, SyscallStatLstat64FunctionHandle.syscallLstat64(host))

internal class SyscallStat64Lstat64(
    private val memoryProvider: ChasmMemoryProvider,
    private val handle: SyscallStatLstat64FunctionHandle,
) : HostFunctionProvider {
    override val function: HostFunction = HostFunction { args, results ->
        val memory = memoryProvider.forCaller()
        val result = handle.execute(
            memory,
            args.readI32(0).asWasmAddr(),
            args.readI32(1).asWasmAddr(),
        )
        results.writeI32(0, result)
    }
}
