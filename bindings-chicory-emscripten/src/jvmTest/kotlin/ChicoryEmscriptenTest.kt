/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import at.released.weh.bindings.chicory.exports.ChicoryEmscriptenStackExports
import at.released.weh.bindings.chicory.memory.ChicoryMemoryAdapter
import at.released.weh.host.CommandArgsProvider
import at.released.weh.host.EmbedderHost
import com.dylibso.chicory.runtime.ByteBufferMemory
import com.dylibso.chicory.runtime.ImportMemory
import com.dylibso.chicory.runtime.ImportValues
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.wasm.Parser
import com.dylibso.chicory.wasm.types.MemoryLimits
import kotlin.test.Test

class ChicoryEmscriptenTest {
    @Test
    fun envAndWasiShareImportedMemoryAfterGrowth() {
        val arguments = listOf("hello", "world")
        val memory = ByteBufferMemory(MemoryLimits(1, 2))
        EmbedderHost {
            commandArgs = CommandArgsProvider { arguments }
        }.use { host ->
            val installer = ChicoryEmscriptenHostInstaller { this.host = host }
            val env = installer.setupEmscriptenFunctions()
            val imports = ImportValues.builder()
                .withFunctions(env.emscriptenFunctions + installer.setupWasiPreview1HostFunctions())
                .addMemory(ImportMemory("env", "memory", memory))
                .build()
            val instance = Instance.builder(Parser.parse(GUEST))
                .withImportValues(imports)
                .withStart(false)
                .build()

            // The constructor grows memory through env, then asks WASI to write argc into the new page.
            env.finalize(instance).initMainThread()
            val argumentCount = instance.export("main").apply().single().toInt()

            assertThat(argumentCount).isEqualTo(arguments.size)
        }
    }

    @Test
    fun growsAndWritesTheMemoryExportedAtIndexOne() {
        checkSelectedMemory(customIndex = null)
    }

    @Test
    fun customProviderOverridesTheMemoryExportForGrowthAndWasi() {
        checkSelectedMemory(customIndex = 0)
    }

    private fun checkSelectedMemory(customIndex: Int?) {
        val arguments = listOf("hello", "world")
        EmbedderHost {
            commandArgs = CommandArgsProvider { arguments }
        }.use { host ->
            val installer = ChicoryEmscriptenHostInstaller {
                this.host = host
                if (customIndex != null) {
                    memoryProvider = { instance -> ChicoryMemoryAdapter(instance.memory(customIndex)) }
                }
            }
            val env = installer.setupEmscriptenFunctions()
            val imports = ImportValues.builder()
                .withFunctions(env.emscriptenFunctions + installer.setupWasiPreview1HostFunctions())
                .build()
            val instance = Instance.builder(Parser.parse(TWO_MEMORIES)).withImportValues(imports).build()
            val selectedIndex = customIndex ?: 1
            val selected = instance.memory(selectedIndex)
            val other = instance.memory(1 - selectedIndex)

            // WASI can write argc only if the heap grew in the same memory.
            env.finalize(instance).initMainThread()

            assertThat(listOf(selected.pages(), other.pages())).containsExactly(2, 1)
            assertThat(selected.readI32(65536).toInt()).isEqualTo(arguments.size)
        }
    }

    @Test
    fun stackPointerUpdatesTheExportedGlobal() {
        // (module (global (export "__stack_pointer") (mut i32) (i32.const 1024)))
        val wasm = "0061736d010000000607017f014180080b0713010f5f5f737461636b5f706f696e7465720300".hexToByteArray()
        val module = Parser.parse(wasm)
        val instance = Instance.builder(module).build()
        val stack = ChicoryEmscriptenStackExports(instance)

        val savedPointer = stack.__stack_pointer
        stack.__stack_pointer = savedPointer - 16

        assertThat(instance.exports().global("__stack_pointer").getValue()).isEqualTo(1008L)
    }

    private companion object {
        // Compiled with wat2wasm --enable-multi-memory
        // (module
        //   (import "env" "emscripten_resize_heap" (func $grow (param i32) (result i32)))
        //   (import "wasi_snapshot_preview1" "args_sizes_get" (func $sizes (param i32 i32) (result i32)))
        //   (memory (export "scratch") 1 2)
        //   (memory (export "memory") 1 2)
        //   (func (export "__wasm_call_ctors")
        //     (drop (call $grow (i32.const 65544)))
        //     (drop (call $sizes (i32.const 65536) (i32.const 65540)))))
        val TWO_MEMORIES = (
            "0061736d01000000010f0360017f017f60027f7f017f60000002460203656e7616656d7363726970" +
                    "74656e5f726573697a655f68656170000016776173695f736e617073686f745f7072657669657731" +
                    "0e617267735f73697a65735f67657400010302010205070201010201010207280307736372617463" +
                    "680200066d656d6f72790201115f5f7761736d5f63616c6c5f63746f727300020a16011400418880" +
                    "0410001a418080044184800410011a0b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module
        //   (import "env" "memory" (memory 1 2))
        //   (import "env" "emscripten_resize_heap" (func $grow (param i32) (result i32)))
        //   (import "wasi_snapshot_preview1" "args_sizes_get" (func $sizes (param i32 i32) (result i32)))
        //   (func (export "__wasm_call_ctors")
        //     (drop (call $grow (i32.const 65544)))
        //     (drop (call $sizes (i32.const 65536) (i32.const 65540))))
        //   (func (export "main") (result i32) (i32.load (i32.const 65536)))
        //   (func (export "grow") (param i32) (result i32) (call $grow (local.get 0)))
        //   (func (export "pages") (result i32) memory.size))
        val GUEST = (
            "0061736d0100000001130460017f017f60027f7f017f6000006000017f02550303656e76066d656d" +
                    "6f72790201010203656e7616656d736372697074656e5f726573697a655f68656170000016776173" +
                    "695f736e617073686f745f70726576696577310e617267735f73697a65735f676574000103050402" +
                    "030003072b04115f5f7761736d5f63616c6c5f63746f72730002046d61696e00030467726f770004" +
                    "05706167657300050a2c0414004188800410001a418080044184800410011a0b0900418080042802" +
                    "000b0600200010000b04003f000b"
            ).hexToByteArray()
    }
}
