/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isZero
import at.released.weh.bindings.chasm.exports.ChasmFunctionBinding
import at.released.weh.host.CommandArgsProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.memory.WASM_MEMORY_PAGE_SIZE
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.dsl.MemoryTypeBuilder
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.memory.readInt
import io.github.charlietap.chasm.embedding.memory.sizeMemory
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import kotlin.test.AfterTest
import kotlin.test.Test

class ChasmResizeHeapTest {
    private val store = store()
    private val host = EmbedderHost { commandArgs = CommandArgsProvider { listOf("hello") } }
    private val otherMemory = memory(
        store,
        MemoryTypeBuilder().apply {
            limits {
                min = 1u
                max = 2u
            }
        }.build(),
    )

    @AfterTest
    fun tearDown() {
        dropStore(store)
        host.close()
    }

    @Test
    fun growsOnlyTheCallingModulesMemory() {
        val guest = createGuest()
        // The usual 20% growth would require 12 pages. Only 11 are allowed.
        val requestedBytes = INITIAL_SIZE + 1

        val result = guest.resize.executeForInt(requestedBytes)

        assertThat(result).isEqualTo(1)
        assertThat(guest.memory.size()).isEqualTo(MAX_SIZE)
        assertThat(otherMemory.size()).isEqualTo(PAGE_SIZE)
    }

    @Test
    fun stackHeapAndWasiUseTheMemoryExportedAtIndexOne() {
        val module = module(TWO_MEMORIES).expect("Cannot decode module")
        val info = moduleInfo(module)
        val builder = ChasmEmscriptenHostBuilder(store) { host = this@ChasmResizeHeapTest.host }
        val env = builder.setupEmscriptenFunctions(info)
        val imports = env.emscriptenFunctions + builder.setupWasiPreview1HostFunctions(info)
        val instance = instance(store, module, imports).expect("Cannot instantiate module")
        val scratch = instance.exports.single { it.name == "scratch" }.value as Memory
        val memory = instance.exports.single { it.name == "memory" }.value as Memory

        // The constructor grows the heap and asks WASI to write argc into the new page.
        env.finalize(instance).initMainThread()

        val cookies = listOf(scratch, memory).map { readInt(store, it, 16).expect("Cannot read stack cookie") }
        assertThat(cookies).containsExactly(0, 0x0213_5467)
        assertThat(listOf(scratch.size(), memory.size())).containsExactly(PAGE_SIZE, 2 * PAGE_SIZE)
        assertThat(readInt(store, memory, PAGE_SIZE).expect("Cannot read argc")).isEqualTo(1)
    }

    @Test
    fun refusesGrowthBeyondTheMaximum() {
        val guest = createGuest()
        val requestedBytes = MAX_SIZE + 1

        val result = guest.resize.executeForInt(requestedBytes)

        assertThat(result).isZero()
        assertThat(guest.memory.size()).isEqualTo(INITIAL_SIZE)
    }

    @Test
    fun usesCustomMemoryWhenProvided() {
        val guest = createGuest(customMemory = otherMemory)
        val requestedBytes = PAGE_SIZE + 1

        val result = guest.resize.executeForInt(requestedBytes)

        assertThat(result).isEqualTo(1)
        assertThat(otherMemory.size()).isEqualTo(2 * PAGE_SIZE)
        assertThat(guest.memory.size()).isEqualTo(INITIAL_SIZE)
    }

    private fun Memory.size(): Int = sizeMemory(store, this).expect("Cannot get memory size")

    private fun createGuest(customMemory: Memory? = null): Guest {
        val module = module(RESIZE_MODULE).expect("Cannot decode resize module")
        val imports = ChasmEmscriptenHostBuilder(store) {
            host = this@ChasmResizeHeapTest.host
            if (customMemory != null) {
                memoryProvider = { customMemory }
            }
        }.setupEmscriptenFunctions(moduleInfo(module)).emscriptenFunctions
        assertThat(imports.map { it.entityName }).containsExactly("emscripten_resize_heap")
        val instance = instance(store, module, imports).expect("Cannot instantiate resize module")
        return Guest(
            memory = instance.exports.single { it.name == "memory" }.value as Memory,
            resize = ChasmFunctionBinding(store, instance, "resize"),
        )
    }

    private class Guest(val memory: Memory, val resize: ChasmFunctionBinding)

    private companion object {
        const val PAGE_SIZE = WASM_MEMORY_PAGE_SIZE.toInt()
        const val INITIAL_SIZE = 10 * PAGE_SIZE
        const val MAX_SIZE = 11 * PAGE_SIZE

        // Compiled with wat2wasm --enable-multi-memory
        // (module
        //   (import "env" "emscripten_resize_heap" (func $grow (param i32) (result i32)))
        //   (import "wasi_snapshot_preview1" "args_sizes_get" (func $sizes (param i32 i32) (result i32)))
        //   (memory (export "scratch") 1 2)
        //   (memory (export "memory") 1 2)
        //   (func (export "emscripten_stack_init"))
        //   (func (export "emscripten_stack_get_end") (result i32) i32.const 16)
        //   (func (export "__wasm_call_ctors")
        //     (drop (call $grow (i32.const 65544)))
        //     (drop (call $sizes (i32.const 65536) (i32.const 65540)))))
        val TWO_MEMORIES = (
            "0061736d0100000001130460017f017f60027f7f017f6000006000017f02460203656e7616656d73" +
                    "6372697074656e5f726573697a655f68656170000016776173695f736e617073686f745f70726576" +
                    "696577310e617267735f73697a65735f6765740001030403020302050702010102010102075b0507" +
                    "736372617463680200066d656d6f7279020115656d736372697074656e5f737461636b5f696e6974" +
                    "000218656d736372697074656e5f737461636b5f6765745f656e640003115f5f7761736d5f63616c" +
                    "6c5f63746f727300040a1e0302000b040041100b14004188800410001a418080044184800410011a" +
                    "0b"
            ).hexToByteArray()

        // Compiled with wat2wasm from the following module:
        // (module
        //   (import "env" "emscripten_resize_heap" (func $resize (param i32) (result i32)))
        //   (memory (export "memory") 10 11)
        //   (func (export "resize") (param i32) (result i32) local.get 0 call $resize))
        val RESIZE_MODULE = (
            "0061736d0100000001060160017f017f021e0103656e7616656d73637269" +
                    "7074656e5f726573697a655f68656170000003020100050401010a0b0713" +
                    "02066d656d6f7279020006726573697a6500010a08010600200010000b"
            ).hexToByteArray()
    }
}
