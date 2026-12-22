/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.MemoryRawSource
import kotlinx.io.Buffer
import kotlinx.io.UnsafeIoApi
import kotlinx.io.unsafe.UnsafeBufferOperations

@OptIn(UnsafeIoApi::class)
internal class ChasmMemoryRawSource(
    private val memory: ChasmMemoryAdapter,
    @IntWasmPtr baseAddr: WasmPtr,
    @IntWasmPtr toAddrExclusive: WasmPtr,
) : MemoryRawSource(baseAddr, toAddrExclusive) {
    override fun readBytesFromMemory(@IntWasmPtr srcAddr: WasmPtr, sink: Buffer, readBytes: Int) {
        // Full range validation prevents a partial copy if a later segment falls outside guest memory.
        memory.checkRange(srcAddr, readBytes.toLong())
        var copied = 0
        while (copied < readBytes) {
            copied += UnsafeBufferOperations.writeToTail(sink, minimumCapacity = 1) { bytes, start, end ->
                val size = (end - start).coerceAtMost(readBytes - copied)
                memory.read(srcAddr + copied, bytes, start, size)
                size
            }
        }
    }
}
