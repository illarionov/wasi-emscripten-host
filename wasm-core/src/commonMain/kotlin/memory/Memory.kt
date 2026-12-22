/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasm.core.memory

import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import kotlinx.io.RawSink
import kotlinx.io.buffered

public interface Memory : ReadOnlyMemory {
    public fun writeI8(@IntWasmPtr addr: WasmPtr, data: Byte)
    public fun writeI16(@IntWasmPtr addr: WasmPtr, data: Short) {
        writeI8(addr, data.toByte())
        writeI8(addr + 1, (data.toInt() ushr Byte.SIZE_BITS).toByte())
    }

    public fun writeI32(@IntWasmPtr addr: WasmPtr, data: Int)
    public fun writeI64(@IntWasmPtr addr: WasmPtr, data: Long)

    /** Copies exactly [size] bytes starting at [offset] in [source]. */
    public fun write(
        @IntWasmPtr addr: WasmPtr,
        source: ByteArray,
        offset: Int = 0,
        size: Int = source.size - offset,
    ) {
        // Local validation is required because empty transfers bypass stream validation.
        require(offset in 0..source.size && size in 0..source.size - offset)
        if (size == 0) return
        sink(addr, addr + size).buffered().use {
            it.write(source, offset, offset + size)
        }
    }

    public fun sink(@IntWasmPtr fromAddr: WasmPtr, @IntWasmPtr toAddrExclusive: WasmPtr): RawSink
}

public fun Memory.writeU8(@IntWasmPtr addr: WasmPtr, data: UByte): Unit = writeI8(addr, data.toByte())

public fun Memory.writeU32(@IntWasmPtr addr: WasmPtr, data: UInt): Unit = writeI32(addr, data.toInt())

public fun Memory.writeU64(@IntWasmPtr addr: WasmPtr, data: ULong): Unit = writeI64(addr, data.toLong())

public fun Memory.writePtr(@IntWasmPtr addr: WasmPtr, @IntWasmPtr data: WasmPtr): Unit = writeI32(addr, data)

public fun Memory.writeNullTerminatedString(
    @IntWasmPtr offset: WasmPtr,
    value: String,
): Int {
    val bytes = value.encodeToByteArray()
    write(offset, bytes)
    writeI8(offset + bytes.size, 0)
    return bytes.size + 1
}

@IntWasmPtr
public fun Memory.sinkWithMaxSize(
    @IntWasmPtr fromAddr: WasmPtr,
    maxSize: Int,
): RawSink = sink(fromAddr, fromAddr + maxSize)
