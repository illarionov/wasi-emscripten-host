/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.memory

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.filesystem.FileSystem
import at.released.weh.wasm.core.WasmModules.DEFAULT_MEMORY_EXPORT_NAME
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory
import io.heapy.kwasm.Instance
import io.heapy.kwasm.MemoryInstance
import io.heapy.kwasm.binary.ExportDesc
import io.heapy.kwasm.binary.IndexType
import kotlinx.io.RawSink
import kotlinx.io.RawSource

/** One provider per set of imports. A linker may instantiate more than one module. */
@InternalWasiEmscriptenHostApi
public class KwasmMemoryProvider(
    private val fileSystem: FileSystem,
) {
    private var cached: Pair<Instance, KwasmMemoryAdapter>? = null

    public operator fun invoke(instance: Instance): KwasmMemoryAdapter {
        val previous = cached
        if (previous != null && previous.first === instance) {
            return previous.second
        }
        val index = when (val export = instance.export(DEFAULT_MEMORY_EXPORT_NAME)?.desc) {
            null -> 0
            is ExportDesc.Memory -> export.index
            else -> error("The `memory` export must be a memory")
        }
        val memory = instance.memories.getOrNull(index) ?: error("No linear memory at index $index")
        val adapter = KwasmMemoryAdapter(memory, fileSystem)
        cached = instance to adapter
        return adapter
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
    override fun readI16(addr: WasmPtr): Short =
        memory.loadU16(addr.toUInt().toLong()).toShort()

    override fun readI32(addr: WasmPtr): Int = memory.loadI32(addr.toUInt().toLong())
    override fun readI64(addr: WasmPtr): Long = memory.loadI64(addr.toUInt().toLong())
    override fun writeI8(addr: WasmPtr, data: Byte): Unit = memory.storeByte(addr.toUInt().toLong(), data.toInt())
    override fun writeI16(addr: WasmPtr, data: Short): Unit =
        memory.storeI16(addr.toUInt().toLong(), data.toInt())

    override fun writeI32(addr: WasmPtr, data: Int): Unit = memory.storeI32(addr.toUInt().toLong(), data)
    override fun writeI64(addr: WasmPtr, data: Long): Unit = memory.storeI64(addr.toUInt().toLong(), data)

    override fun read(addr: WasmPtr, destination: ByteArray, offset: Int, size: Int) {
        // Local validation is required because empty transfers bypass offset validation in KWasm.
        require(offset in 0..destination.size && size in 0..destination.size - offset)
        if (size == 0) return
        memory.loadInto(addr.toUInt().toLong(), destination, offset, size)
    }

    override fun source(fromAddr: WasmPtr, toAddrExclusive: WasmPtr): RawSource =
        KwasmMemoryRawSource(memory, fromAddr, toAddrExclusive)

    override fun write(addr: WasmPtr, source: ByteArray, offset: Int, size: Int) {
        // Local validation is required because empty transfers bypass offset validation in KWasm.
        require(offset in 0..source.size && size in 0..source.size - offset)
        if (size == 0) return
        memory.store(addr.toUInt().toLong(), source, offset, size)
    }

    override fun sink(fromAddr: WasmPtr, toAddrExclusive: WasmPtr): RawSink =
        KwasmMemoryRawSink(memory, fromAddr, toAddrExclusive)
}
