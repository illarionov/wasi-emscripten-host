/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.memory

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.filesystem.FileSystem
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory
import io.heapy.kwasm.Instance
import io.heapy.kwasm.MemoryInstance
import io.heapy.kwasm.binary.IndexType
import kotlinx.io.RawSink
import kotlinx.io.RawSource

/** One provider per set of imports. A linker may instantiate more than one module. */
@InternalWasiEmscriptenHostApi
public class KwasmMemoryProvider(
    private val fileSystem: FileSystem,
) {
    private var cached: KwasmMemoryAdapter? = null

    public operator fun invoke(instance: Instance): KwasmMemoryAdapter {
        val memory = instance.memories.singleOrNull() ?: error("Expected one linear memory")
        val adapter = cached
        if (adapter != null && adapter.memory === memory) {
            return adapter
        }
        return KwasmMemoryAdapter(memory, fileSystem).also { cached = it }
    }
}

@InternalWasiEmscriptenHostApi
public class KwasmMemoryAdapter internal constructor(
    public val memory: MemoryInstance,
    fileSystem: FileSystem,
) : Memory {
    init {
        require(memory.indexType == IndexType.I32) { "WEH requires wasm32 memory" }
    }

    internal val reader by lazy { createReader(this, fileSystem) }
    internal val writer by lazy { createWriter(this, fileSystem) }

    override fun readI8(addr: WasmPtr): Byte = memory.loadByte(addr.toUInt().toLong()).toByte()
    override fun readI32(addr: WasmPtr): Int = memory.loadI32(addr.toUInt().toLong())
    override fun readI64(addr: WasmPtr): Long = memory.loadI64(addr.toUInt().toLong())
    override fun writeI8(addr: WasmPtr, data: Byte): Unit = memory.storeByte(addr.toUInt().toLong(), data.toInt())
    override fun writeI32(addr: WasmPtr, data: Int): Unit = memory.storeI32(addr.toUInt().toLong(), data)
    override fun writeI64(addr: WasmPtr, data: Long): Unit = memory.storeI64(addr.toUInt().toLong(), data)

    override fun source(fromAddr: WasmPtr, toAddrExclusive: WasmPtr): RawSource =
        KwasmMemoryRawSource(memory, fromAddr, toAddrExclusive)

    override fun sink(fromAddr: WasmPtr, toAddrExclusive: WasmPtr): RawSink =
        KwasmMemoryRawSink(memory, fromAddr, toAddrExclusive)
}
