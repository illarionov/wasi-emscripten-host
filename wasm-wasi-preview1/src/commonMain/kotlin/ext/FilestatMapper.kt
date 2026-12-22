/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MagicNumber")

package at.released.weh.wasi.preview1.ext

import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.op.stat.timeNanos
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

internal const val FILESTAT_PACKED_SIZE = 64

internal fun StructStat.writeTo(memory: Memory, address: WasmPtr): Unit = with(memory) {
    val wasiFiletype = type.toWasiFiletype()
    writeI64(address, deviceId)
    writeI64(address + 8, inode)
    writeI32(address + 16, wasiFiletype.code)
    writeI32(address + 20, 0)
    writeI64(address + 24, links)
    writeI64(address + 32, size)
    writeI64(address + 40, accessTime.timeNanos)
    writeI64(address + 48, modificationTime.timeNanos)
    writeI64(address + 56, changeStatusTime.timeNanos)
}
