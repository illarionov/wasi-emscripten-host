/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MagicNumber")

package at.released.weh.wasi.preview1.ext

import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

internal const val DIRENT_PACKED_SIZE = 24

internal fun Memory.writeDirent(address: WasmPtr, entry: DirEntry, nameSize: Int, remaining: Int) {
    val type = entry.type.toWasiFiletype()
    if (remaining >= DIRENT_PACKED_SIZE) {
        writeI64(address, entry.cookie)
        writeI64(address + 8, entry.inode)
        writeI32(address + 16, nameSize)
        writeI32(address + 20, type.code)
        return
    }

    // WASI allows the last header to end in the middle of any little-endian field.
    repeat(remaining) { offset ->
        val value = when (offset) {
            in 0..7 -> entry.cookie ushr (offset * 8)
            in 8..15 -> entry.inode ushr ((offset - 8) * 8)
            in 16..19 -> nameSize.toLong() ushr ((offset - 16) * 8)
            else -> type.code.toLong() ushr ((offset - 20) * 8)
        }
        writeI8(address + offset, value.toByte())
    }
}
