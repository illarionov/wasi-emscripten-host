/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import arrow.core.Either
import arrow.core.flatMap
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.wasi.preview1.type.Errno
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.ReadOnlyMemory
import at.released.weh.wasm.core.memory.WASM_MEMORY_PAGE_SIZE
import kotlinx.io.EOFException
import kotlinx.io.IOException

internal fun ReadOnlyMemory.readPathString(
    @IntWasmPtr(Byte::class) path: WasmPtr,
    pathSize: Int,
): Either<Errno, VirtualPath> = Either.catch {
    require(pathSize >= 0)
    // A guest can supply a large length for a tiny memory. Probe the end before allocating a large array.
    if (pathSize > WASM_MEMORY_PAGE_SIZE) {
        val lastByte = path.toUInt().toLong() + pathSize - 1
        require(lastByte <= UInt.MAX_VALUE.toLong())
        readI8(lastByte.toInt())
    }
    ByteArray(pathSize).also { read(path, it) }
}.mapLeft {
    when (it) {
        is IllegalArgumentException, is IllegalStateException -> Errno.INVAL
        is IOException -> Errno.IO
        is EOFException -> Errno.IO
        else -> Errno.FAULT
    }
}.flatMap { bytes ->
    VirtualPath.decodeOwnedUtf8(bytes).mapLeft { Errno.INVAL }
}
