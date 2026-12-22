/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.emcripten.runtime.ext

import arrow.core.Either
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.ReadOnlyMemory
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

internal fun ReadOnlyMemory.readNullTerminatedPath(
    @IntWasmPtr(Byte::class) address: WasmPtr,
): Either<PathError, VirtualPath> {
    check(address != 0)
    val bytes = Buffer()
    var offset = address
    while (true) {
        val byte = readI8(offset++)
        if (byte == 0.toByte()) break
        bytes.writeByte(byte)
    }
    return VirtualPath.decodeOwnedUtf8(bytes.readByteArray())
}
