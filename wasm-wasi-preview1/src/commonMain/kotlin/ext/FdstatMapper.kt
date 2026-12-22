/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import at.released.weh.filesystem.op.fdattributes.FdAttributesResult
import at.released.weh.wasi.preview1.type.Fdstat
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

internal fun FdAttributesResult.toFdstat(): Fdstat = Fdstat(
    fsFiletype = type.toWasiFiletype(),
    fsFlags = WasiFdFlagsMapper.getWasiFlags(flags),
    fsRightsBase = WasiRightsMapper.getWasiRights(rights),
    fsRightsInheriting = WasiRightsMapper.getWasiRights(inheritingRights),
)

internal fun Fdstat.writeTo(memory: Memory, address: WasmPtr): Unit = with(memory) {
    writeI8(address, fsFiletype.code.toByte())
    writeI8(address + 1, 0) // Padding
    writeI16(address + 2, fsFlags)
    writeI32(address + 4, 0) // Padding
    writeI64(address + 8, fsRightsBase)
    writeI64(address + 16, fsRightsInheriting)
}
