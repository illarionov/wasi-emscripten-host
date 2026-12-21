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
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.memory.WASM_MEMORY_PAGE_SIZE
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.dsl.MemoryTypeBuilder
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.memory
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
    private val host = EmbedderHost { }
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
