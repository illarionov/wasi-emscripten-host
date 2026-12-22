/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MagicNumber")

package at.released.weh.emcripten.runtime.include.sys

import at.released.weh.emcripten.runtime.include.sys.FileTypeFlag.fileTypeToFileMode
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.op.stat.timeMillis
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory

internal fun StructStat.writeTo(memory: Memory, address: WasmPtr): Unit = with(memory) {
    writeI32(address, deviceId.toInt())
    writeI32(address + 4, modeType)
    writeI32(address + 8, links.toInt())
    writeI32(address + 12, usedId.toInt())
    writeI32(address + 16, groupId.toInt())
    writeI32(address + 20, specialFileDeviceId.toInt())
    writeI64(address + 24, size)
    writeI32(address + 32, 4096)
    writeI32(address + 36, blocks.toInt())
    writeTimespec(address + 40, accessTime.timeMillis)
    writeTimespec(address + 56, modificationTime.timeMillis)
    writeTimespec(address + 72, changeStatusTime.timeMillis)
    writeI64(address + 88, inode)
}

private fun Memory.writeTimespec(address: WasmPtr, timeMillis: Long) {
    writeI64(address, timeMillis / 1000)
    writeI32(address + 8, (1000 * (timeMillis % 1000)).toInt())
    writeI32(address + 12, 0)
}

internal val StructStat.modeType: Int get() = mode or fileTypeToFileMode(type)
