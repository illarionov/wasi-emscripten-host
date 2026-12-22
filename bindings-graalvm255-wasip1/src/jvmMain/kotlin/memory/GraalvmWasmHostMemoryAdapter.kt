/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory
import com.oracle.truffle.api.Truffle
import com.oracle.truffle.api.frame.FrameInstance.FrameAccess.READ_ONLY
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import org.graalvm.polyglot.Context
import org.graalvm.wasm.WasmInstance
import org.graalvm.wasm.memory.WasmMemory
import org.graalvm.wasm.memory.WasmMemoryLibrary

internal val memoryLibrary: WasmMemoryLibrary = WasmMemoryLibrary.getUncached()

/**
 * [Memory] implementation based on GraalVM [WasmMemory].
 */
@InternalWasiEmscriptenHostApi
public class GraalvmWasmHostMemoryAdapter : Memory {
    internal var memoryIndex: Int = 0
    private var boundMemory: WasmMemory? = null

    internal fun bind(memory: WasmMemory) {
        boundMemory = memory
    }

    // A Wasm start section can call the host before newInstance() returns. In that case the
    // caller is already on the Truffle stack. Look it up only once, on the first such call.
    internal val wasmMemory: WasmMemory
        get() = boundMemory ?: callingInstance().memory(memoryIndex).also(::bind)

    private fun callingInstance(): WasmInstance {
        val caller = Truffle.getRuntime().iterateFrames { frame ->
            val arguments = frame.getFrame(READ_ONLY).arguments
            arguments.firstOrNull() as? WasmInstance
        }
        return checkNotNull(caller) { "No calling WebAssembly instance" }
    }

    public fun sharedMemory(context: Context): MemorySource.ExistingMemory {
        require(wasmMemory.isShared) { "Worker threads require shared WebAssembly memory" }
        return MemorySource.ExistingMemory(context.asValue(wasmMemory))
    }

    public val isShared: Boolean get() = boundMemory?.isShared == true
    public val sizeInPages: Long get() = memoryLibrary.size(wasmMemory)
    public val maxSizeInPages: Long get() = wasmMemory.maxAllowedSize()
    public fun grow(pages: Long): Long = memoryLibrary.grow(wasmMemory, pages)

    override fun readI8(@IntWasmPtr addr: WasmPtr): Byte {
        return memoryLibrary.load_i32_8u(wasmMemory, null, addr.toLong()).toByte()
    }

    override fun readI16(@IntWasmPtr addr: WasmPtr): Short =
        memoryLibrary.load_i32_16s(wasmMemory, null, addr.toLong()).toShort()

    override fun readI32(@IntWasmPtr addr: WasmPtr): Int {
        return memoryLibrary.load_i32(wasmMemory, null, addr.toLong())
    }

    override fun readI64(@IntWasmPtr addr: WasmPtr): Long {
        return memoryLibrary.load_i64(wasmMemory, null, addr.toLong())
    }

    override fun read(@IntWasmPtr addr: WasmPtr, destination: ByteArray, offset: Int, size: Int) {
        // Array slice validation is required here because empty transfers bypass the runtime.
        require(offset in 0..destination.size && size in 0..destination.size - offset)
        if (size == 0) return
        // Separate guest range validation is required because the backing buffer can exceed the guest size.
        wasmMemory.checkRange(addr, size.toLong())
        memoryLibrary.copyToBuffer(wasmMemory, null, destination, addr.toLong(), offset, size)
    }

    override fun source(@IntWasmPtr fromAddr: WasmPtr, @IntWasmPtr toAddrExclusive: WasmPtr): RawSource {
        return GraalvmMemoryRawSource(wasmMemory, fromAddr, toAddrExclusive)
    }

    override fun writeI8(@IntWasmPtr addr: WasmPtr, data: Byte) {
        memoryLibrary.store_i32_8(wasmMemory, null, addr.toLong(), data)
    }

    override fun writeI16(@IntWasmPtr addr: WasmPtr, data: Short): Unit =
        memoryLibrary.store_i32_16(wasmMemory, null, addr.toLong(), data)

    override fun writeI32(@IntWasmPtr addr: WasmPtr, data: Int) {
        memoryLibrary.store_i32(wasmMemory, null, addr.toLong(), data)
    }

    override fun writeI64(@IntWasmPtr addr: WasmPtr, data: Long) {
        memoryLibrary.store_i64(wasmMemory, null, addr.toLong(), data)
    }

    override fun write(@IntWasmPtr addr: WasmPtr, source: ByteArray, offset: Int, size: Int) {
        // Array slice validation is required here because empty transfers bypass the runtime.
        require(offset in 0..source.size && size in 0..source.size - offset)
        if (size == 0) return
        // Separate guest range validation is required because the backing buffer can exceed the guest size.
        wasmMemory.checkRange(addr, size.toLong())
        memoryLibrary.initialize(wasmMemory, null, source, offset, addr.toLong(), size)
    }

    override fun sink(@IntWasmPtr fromAddr: WasmPtr, @IntWasmPtr toAddrExclusive: WasmPtr): RawSink {
        return GraalvmMemoryRawSink(wasmMemory, fromAddr, toAddrExclusive)
    }
}

internal fun WasmMemory.checkRange(addr: WasmPtr, size: Long) {
    // Validation must use the guest size because the backing buffer can have spare capacity after growth.
    check(addr >= 0 && size >= 0 && size <= memoryLibrary.byteSize(this) - addr) {
        "Cannot access $size bytes of WebAssembly memory at $addr"
    }
}
