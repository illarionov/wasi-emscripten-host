/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

// Detekt 1.x cannot parse named context parameters.
@file:Suppress("Wrapping", "NoUnusedImports", "UnusedImports", "SpacingAroundColon")

package at.released.weh.bindings.chasm.memory

import at.released.weh.bindings.chasm.ext.orThrow
import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.filesystem.FileSystem
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory
import io.github.charlietap.chasm.embedding.memory.growMemory
import io.github.charlietap.chasm.embedding.memory.readByte
import io.github.charlietap.chasm.embedding.memory.readBytes
import io.github.charlietap.chasm.embedding.memory.readInt
import io.github.charlietap.chasm.embedding.memory.readLong
import io.github.charlietap.chasm.embedding.memory.sizeMemory
import io.github.charlietap.chasm.embedding.memory.writeByte
import io.github.charlietap.chasm.embedding.memory.writeBytes
import io.github.charlietap.chasm.embedding.memory.writeInt
import io.github.charlietap.chasm.embedding.memory.writeLong
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.getOrElse
import io.github.charlietap.chasm.host.HostMemory
import io.github.charlietap.chasm.host.HostModuleInstance
import io.github.charlietap.chasm.host.HostResources
import io.github.charlietap.chasm.host.growMemory
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import kotlin.concurrent.Volatile
import io.github.charlietap.chasm.embedding.shapes.Memory as ChasmMemory

@InternalWasiEmscriptenHostApi
public sealed class ChasmMemoryAdapter : Memory {
    public abstract val byteSize: Int

    context(_: HostModuleInstance, _: HostResources)
    public abstract fun grow(pagesToAdd: Int): Int

    @Volatile
    private var cachedReader: ChasmWasiMemoryReader? = null

    internal fun wasiReader(fileSystem: FileSystem): ChasmWasiMemoryReader {
        val cached = cachedReader
        if (cached != null && cached.fileSystem === fileSystem) {
            return cached
        }
        return createWasiMemoryReader(this, fileSystem).also { cachedReader = it }
    }

    @Volatile
    private var cachedWriter: ChasmWasiMemoryWriter? = null

    internal fun wasiWriter(fileSystem: FileSystem): ChasmWasiMemoryWriter {
        val cached = cachedWriter
        if (cached != null && cached.fileSystem === fileSystem) {
            return cached
        }
        return createWasiMemoryWriter(this, fileSystem).also { cachedWriter = it }
    }

    internal fun checkRange(addr: WasmPtr, size: Long) {
        check(addr >= 0 && size >= 0 && size <= byteSize.toLong() - addr) {
            "Cannot access $size bytes of WebAssembly memory at $addr"
        }
    }

    override fun source(fromAddr: WasmPtr, toAddrExclusive: WasmPtr): RawSource =
        ChasmMemoryRawSource(this, fromAddr, toAddrExclusive)

    override fun sink(fromAddr: WasmPtr, toAddrExclusive: WasmPtr): RawSink =
        ChasmMemoryRawSink(this, fromAddr, toAddrExclusive)
}

internal class CallerMemory(
    val memory: HostMemory,
    private val memoryIndex: Int = 0,
) : ChasmMemoryAdapter() {
    override val byteSize: Int get() = memory.byteSize

    context(_: HostModuleInstance, _: HostResources)
    override fun grow(pagesToAdd: Int): Int = growMemory(memoryIndex, pagesToAdd)

    override fun readI8(addr: WasmPtr): Byte = memory.readI8(addr)
    override fun readI16(addr: WasmPtr): Short = memory.readI16(addr)
    override fun readI32(addr: WasmPtr): Int = memory.readI32(addr)
    override fun readI64(addr: WasmPtr): Long = memory.readI64(addr)
    override fun writeI8(addr: WasmPtr, data: Byte) = memory.writeI8(addr, data)
    override fun writeI16(addr: WasmPtr, data: Short) = memory.writeI16(addr, data)
    override fun writeI32(addr: WasmPtr, data: Int) = memory.writeI32(addr, data)
    override fun writeI64(addr: WasmPtr, data: Long) = memory.writeI64(addr, data)

    override fun read(addr: WasmPtr, destination: ByteArray, offset: Int, size: Int) {
        // Local validation is unnecessary because HostMemory validates both ranges.
        memory.read(destination, addr, size, offset)
    }

    override fun write(addr: WasmPtr, source: ByteArray, offset: Int, size: Int) {
        // Local validation is unnecessary because HostMemory validates both ranges.
        memory.write(addr, source, offset, size)
    }
}

internal class StoreMemory(
    private val store: Store,
    val memory: ChasmMemory,
) : ChasmMemoryAdapter() {
    override val byteSize: Int get() = sizeMemory(store, memory).orThrow()

    context(_: HostModuleInstance, _: HostResources)
    override fun grow(pagesToAdd: Int): Int = growMemory(store, memory, pagesToAdd).getOrElse(-1)

    override fun readI8(addr: WasmPtr): Byte = readByte(store, memory, addr).orThrow()
    override fun readI32(addr: WasmPtr): Int = readInt(store, memory, addr).orThrow()
    override fun readI64(addr: WasmPtr): Long = readLong(store, memory, addr).orThrow()
    override fun writeI8(addr: WasmPtr, data: Byte) = writeByte(store, memory, addr, data).orThrow()
    override fun writeI32(addr: WasmPtr, data: Int) = writeInt(store, memory, addr, data).orThrow()
    override fun writeI64(addr: WasmPtr, data: Long) = writeLong(store, memory, addr, data).orThrow()

    override fun read(addr: WasmPtr, destination: ByteArray, offset: Int, size: Int) {
        // Local validation is unnecessary because Chasm reports invalid ranges in the result.
        readBytes(store, memory, destination, addr, size, offset).orThrow()
    }

    override fun write(addr: WasmPtr, source: ByteArray, offset: Int, size: Int) {
        // Local validation is unnecessary because Chasm reports invalid ranges in the result.
        writeBytes(store, memory, addr, source, offset, size).orThrow()
    }
}
