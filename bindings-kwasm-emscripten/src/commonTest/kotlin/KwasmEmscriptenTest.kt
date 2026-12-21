/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm

import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.prop
import at.released.weh.host.EmbedderHost
import at.released.weh.host.EntropySource
import io.heapy.kwasm.Instance
import io.heapy.kwasm.LinkException
import io.heapy.kwasm.Linker
import io.heapy.kwasm.MemoryInstance
import io.heapy.kwasm.Store
import io.heapy.kwasm.Value
import io.heapy.kwasm.binary.Limits
import io.heapy.kwasm.binary.MemoryType
import io.heapy.kwasm.binary.Module
import io.heapy.kwasm.wat.WatComposer
import kotlinx.coroutines.runBlocking
import kotlin.test.Test

class KwasmEmscriptenTest {
    @Test
    fun constructorWritesToImportedMemoryAndMainGrowsHeap() {
        val wat = """
            (module
              (import "env" "memory" (memory 1 2))
              (import "env" "getentropy" (func (param i32 i32) (result i32)))
              (import "env" "emscripten_resize_heap" (func (param i32) (result i32)))
              (func (export "__wasm_call_ctors") i32.const 16 i32.const 4 call 0 drop)
              (func (export "main") (result i32) i32.const 65537 call 1))
        """.trimIndent()
        val memory = MemoryInstance(MemoryType(Limits(1u, 2u)))
        val linker = Linker().defineMemory("env", "memory", memory)

        withGuest(wat, linker) { runtime, instance ->
            runtime.initMainThread()
            val result = instance.invoke("main")

            assertThat(result).isEqualTo(listOf(Value.I32(1)))
            assertThat(memory.sizeInPages).isEqualTo(2UL)
            assertThat(memory.loadI32(16)).isEqualTo(0x2a2a2a2a)
        }
    }

    @Test
    fun stackAndHeapUseTheMemoryExportedAtIndexOne() {
        val wat = """
            (module
              (import "env" "emscripten_resize_heap" (func (param i32) (result i32)))
              (memory 1 2)
              (memory (export "memory") 1 2)
              (func (export "emscripten_stack_init"))
              (func (export "emscripten_stack_get_end") (result i32) i32.const 16)
              (func (export "__wasm_call_ctors") i32.const 65537 call 0 drop))
        """.trimIndent()

        withGuest(wat, Linker()) { runtime, instance ->
            runtime.initMainThread()

            val (scratch, memory) = instance.memories
            assertThat(scratch).all {
                prop(MemoryInstance::sizeInPages).isEqualTo(1UL)
                prop("stack cookie") { it.loadI32(16) }.isEqualTo(0)
            }
            assertThat(memory).all {
                prop(MemoryInstance::sizeInPages).isEqualTo(2UL)
                prop("stack cookie") { it.loadI32(16) }.isEqualTo(0x0213_5467)
            }
        }
    }

    @Test
    fun constructorCanRunWithoutMemory() {
        val wat = """(module (func (export "__wasm_call_ctors")))"""

        withGuest(wat, Linker()) { runtime, instance ->
            runtime.initMainThread()

            assertThat(instance.memories).isEmpty()
        }
    }

    @Test
    fun rejectsFunctionExportedAsMemoryOnFirstAccess() {
        val wat = """
            (module
              (import "env" "getentropy" (func (param i32 i32) (result i32)))
              (memory 1)
              (func (export "memory"))
              (func (export "__wasm_call_ctors") i32.const 16 i32.const 4 call 0 drop))
        """.trimIndent()

        withGuest(wat, Linker()) { runtime, _ ->
            val failure = assertFailure { runtime.initMainThread() }

            failure.isInstanceOf<IllegalStateException>()
        }
    }

    @Test
    fun growsOnlyToTheRequestedSizeWhenSpareCapacityExceedsLimit() {
        val memory = MemoryInstance(MemoryType(Limits(10u, 11u)))
        val oneMoreByte = memory.byteSize + 1

        val success = memory.resizeHeap(oneMoreByte)

        assertThat(success).isEqualTo(1)
        assertThat(memory.sizeInPages).isEqualTo(11UL)

        val rejected = memory.resizeHeap(memory.byteSize + 1)

        assertThat(rejected).isEqualTo(0)
        assertThat(memory.sizeInPages).isEqualTo(11UL)
    }

    @Test
    fun constructorCorruptingTheStackCookieIsDetected() {
        val wat = """
            (module
              (memory 1)
              (func (export "emscripten_stack_init"))
              (func (export "emscripten_stack_get_end") (result i32) i32.const 16)
              (func (export "__wasm_call_ctors") i32.const 16 i32.const 0 i32.store))
        """.trimIndent()

        val failure = assertFailure {
            withGuest(wat, Linker()) { runtime, _ -> runtime.initMainThread() }
        }

        failure.isInstanceOf<IllegalStateException>().prop(Throwable::message).isEqualTo("Stack overflow at 0x10")
    }

    @Test
    fun unsupportedReentrantImportFailsAtLinkTime() {
        val wat = """
            (module (import "env" "__handle_stack_overflow" (func (param i32))))
        """.trimIndent()

        val failure = assertFailure { withGuest(wat, Linker()) { _, _ -> error("Unexpected instantiation") } }

        failure.isInstanceOf<LinkException>().all {
            prop(LinkException::importModule).isEqualTo("env")
            prop(LinkException::importName).isEqualTo("__handle_stack_overflow")
        }
    }

    private fun withGuest(
        wat: String,
        linker: Linker,
        block: suspend (KwasmEmscriptenRuntime, Instance) -> Unit,
    ) {
        val module = Module.decode(WatComposer.compose(wat))
        EmbedderHost {
            entropySource = EntropySource { size -> ByteArray(size) { 42 } }
        }.use { host ->
            val installer = KwasmEmscriptenHostInstaller(host)
            installer.install(linker, module)
            val store = Store()
            try {
                val instance = linker.instantiate(module, store)
                runBlocking { block(installer.finalize(instance), instance) }
            } finally {
                store.cancel()
            }
        }
    }
}
