/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.emcripten.runtime.function

import arrow.core.flatMap
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_MKDIRAT
import at.released.weh.emcripten.runtime.ext.fromRawDirFd
import at.released.weh.emcripten.runtime.ext.negativeErrnoCode
import at.released.weh.emcripten.runtime.ext.readNullTerminatedPath
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.model.FileMode
import at.released.weh.filesystem.op.mkdir.Mkdir
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.ReadOnlyMemory

public class SyscallMkdiratFunctionHandle(
    host: EmbedderHost,
) : EmscriptenHostFunctionHandle(SYSCALL_MKDIRAT, host) {
    public fun execute(
        memory: ReadOnlyMemory,
        rawDirFd: Int,
        @IntWasmPtr(Byte::class) pathnamePtr: WasmPtr,
        @FileMode rawMode: Int,
    ): Int {
        return memory.readNullTerminatedPath(pathnamePtr).flatMap { virtualPath ->
            host.fileSystem.execute(
                operation = Mkdir,
                input = Mkdir(
                    path = virtualPath,
                    baseDirectory = BaseDirectory.fromRawDirFd(rawDirFd),
                    mode = rawMode,
                    failIfExists = true,
                ),
            )
        }.negativeErrnoCode()
    }
}
