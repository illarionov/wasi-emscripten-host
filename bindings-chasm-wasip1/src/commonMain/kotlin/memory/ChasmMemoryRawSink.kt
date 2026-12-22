/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.MemoryRawSink
import kotlinx.io.Buffer
import kotlinx.io.UnsafeIoApi
import kotlinx.io.unsafe.UnsafeBufferOperations

@OptIn(UnsafeIoApi::class)
internal class ChasmMemoryRawSink(
    private val memory: ChasmMemoryAdapter,
    @IntWasmPtr baseAddr: WasmPtr,
    @IntWasmPtr toAddrExclusive: WasmPtr,
) : MemoryRawSink(baseAddr, toAddrExclusive) {
    override fun writeBytesToMemory(source: Buffer, toAddr: WasmPtr, byteCount: Long) {
        source.require(byteCount)
        // Full range validation prevents a partial copy if a later segment falls outside guest memory.
        memory.checkRange(toAddr, byteCount)
        val total = byteCount.toInt()
        var written = 0
        while (written < total) {
            written += UnsafeBufferOperations.readFromHead(source) { bytes, start, end ->
                val size = (end - start).coerceAtMost(total - written)
                memory.write(toAddr + written, bytes, start, size)
                size
            }
        }
    }
}
