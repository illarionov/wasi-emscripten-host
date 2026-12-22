/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.function

import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import at.released.weh.filesystem.op.fdattributes.FdAttributes
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.preview1.WasiPreview1HostFunction.FD_FDSTAT_GET
import at.released.weh.wasi.preview1.ext.foldToErrno
import at.released.weh.wasi.preview1.ext.toFdstat
import at.released.weh.wasi.preview1.ext.writeTo
import at.released.weh.wasi.preview1.type.Errno
import at.released.weh.wasi.preview1.type.Fdstat
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

public class FdFdstatGetFunctionHandle(
    host: EmbedderHost,
) : WasiPreview1HostFunctionHandle(FD_FDSTAT_GET, host) {
    public fun execute(
        memory: Memory,
        @IntFileDescriptor fd: FileDescriptor,
        @IntWasmPtr(Fdstat::class) dstAddr: WasmPtr,
    ): Errno {
        return host.fileSystem.execute(FdAttributes, FdAttributes(fd))
            .onRight { attributes -> attributes.toFdstat().writeTo(memory, dstAddr) }
            .foldToErrno()
    }
}
