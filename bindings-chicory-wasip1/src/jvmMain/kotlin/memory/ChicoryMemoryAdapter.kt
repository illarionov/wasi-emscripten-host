/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.memory

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import com.dylibso.chicory.runtime.Memory as ChicoryMemory

@Suppress("BLANK_LINE_BETWEEN_PROPERTIES")
public class ChicoryMemoryAdapter(
    @InternalWasiEmscriptenHostApi public val wasmMemory: ChicoryMemory,
) : Memory {
    override fun readI8(@IntWasmPtr addr: WasmPtr): Byte {
        return wasmMemory.read(addr)
    }

    override fun readI16(@IntWasmPtr addr: WasmPtr): Short =
        wasmMemory.readShort(addr)

    override fun readI32(@IntWasmPtr addr: WasmPtr): Int {
        return wasmMemory.readI32(addr).toInt()
    }

    override fun readI64(@IntWasmPtr addr: WasmPtr): Long {
        return wasmMemory.readI64(addr)
    }

    override fun read(@IntWasmPtr addr: WasmPtr, destination: ByteArray, offset: Int, size: Int) {
        // Early destination validation avoids allocating and reading guest data for an invalid slice.
        require(offset in 0..destination.size && size in 0..destination.size - offset)
        if (size == 0) return
        wasmMemory.readBytes(addr, size).copyInto(destination, offset)
    }

    override fun source(@IntWasmPtr fromAddr: WasmPtr, @IntWasmPtr toAddrExclusive: WasmPtr): RawSource {
        return ChicoryMemoryRawSource(wasmMemory, fromAddr, toAddrExclusive)
    }

    override fun writeI8(@IntWasmPtr addr: WasmPtr, data: Byte) {
        wasmMemory.writeByte(addr, data)
    }

    override fun writeI16(@IntWasmPtr addr: WasmPtr, data: Short): Unit =
        wasmMemory.writeShort(addr, data)

    override fun writeI32(@IntWasmPtr addr: WasmPtr, data: Int) {
        wasmMemory.writeI32(addr, data)
    }

    override fun writeI64(@IntWasmPtr addr: WasmPtr, data: Long) {
        wasmMemory.writeLong(addr, data)
    }

    override fun write(@IntWasmPtr addr: WasmPtr, source: ByteArray, offset: Int, size: Int) {
        // Source slice validation is required here because empty writes bypass the runtime.
        require(offset in 0..source.size && size in 0..source.size - offset)
        if (size == 0) return
        wasmMemory.write(addr, source, offset, size)
    }

    override fun sink(@IntWasmPtr fromAddr: WasmPtr, @IntWasmPtr toAddrExclusive: WasmPtr): RawSink {
        return ChicoryMemoryRawSink(wasmMemory, fromAddr, toAddrExclusive)
    }
}
