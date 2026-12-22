/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.emcripten.runtime.include

import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.ReadOnlyMemory

/**
 * <include/fcntl.h> struct flock
 */
@Suppress("PropertyName", "ConstructorParameterNaming")
internal data class StructFlock(
    val l_type: Short,
    val l_whence: Short,
    val l_start: Long,
    val l_len: Long,
    val l_pid: pid_t,
) {
    companion object {
        @Suppress("MagicNumber")
        fun unpack(memory: ReadOnlyMemory, address: WasmPtr): StructFlock = StructFlock(
            l_type = memory.readI16(address),
            l_whence = memory.readI16(address + 2),
            l_start = memory.readI64(address + 8),
            l_len = memory.readI64(address + 16),
            l_pid = memory.readI32(address + 24),
        )
    }
}
