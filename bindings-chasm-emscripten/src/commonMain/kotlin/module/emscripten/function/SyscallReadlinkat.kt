/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.module.emscripten.function

import at.released.weh.bindings.chasm.ext.asWasmAddr
import at.released.weh.bindings.chasm.memory.ChasmMemoryProvider
import at.released.weh.bindings.chasm.module.emscripten.HostFunctionProvider
import at.released.weh.emcripten.runtime.function.SyscallReadlinkatFunctionHandle
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.writeI32

internal class SyscallReadlinkat(
    host: EmbedderHost,
    private val memoryProvider: ChasmMemoryProvider,
) : HostFunctionProvider {
    private val handle = SyscallReadlinkatFunctionHandle(host)
    override val function: HostFunction = HostFunction { args, results ->
        val memory = memoryProvider.forCaller()
        val sizeOrErrno = handle.execute(
            memory,
            rawDirFd = args.readI32(0),
            pathnamePtr = args.readI32(1).asWasmAddr(),
            buf = args.readI32(2).asWasmAddr(),
            bufSize = args.readI32(3),
        )
        results.writeI32(0, sizeOrErrno)
    }
}
