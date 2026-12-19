/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import at.released.weh.filesystem.FileSystem
import at.released.weh.wasi.preview1.memory.WasiMemoryReader
import at.released.weh.wasi.preview1.memory.WasiMemoryWriter

internal actual fun createDirectReader(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryReader,
): WasiMemoryReader =
    createArrayReader(caller, fileSystem, fallback)

internal actual fun createDirectWriter(
    caller: CallerMemory,
    fileSystem: FileSystem,
    fallback: WasiMemoryWriter,
): WasiMemoryWriter =
    createArrayWriter(caller, fileSystem, fallback)

internal actual inline fun <T> tryChasmApi(block: () -> T): T? = try {
    block()
} catch (_: UnsupportedOperationException) {
    null
}
