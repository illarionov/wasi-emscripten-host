/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.wasip1

import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsAtLeast
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isSameInstanceAs
import assertk.assertions.prop
import at.released.weh.bindings.chicory.memory.ChicoryMemoryAdapter
import at.released.weh.bindings.chicory.memory.DefaultChicoryMemoryProvider
import at.released.weh.filesystem.test.fixtures.stdio.TestSinkProvider
import at.released.weh.host.EmbedderHost
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.wasm.Parser
import kotlin.test.Test

class ChicoryWasiPreview1BuilderTest {
    @Test
    fun ignoresUnrelatedMemoryExports() {
        // (module (memory 1) (memory (export "buffer") 1))
        val wasm = "0061736d0100000005050200010001070a01066275666665720201".hexToByteArray()
        val instance = Instance.builder(Parser.parse(wasm)).build()

        val adapter = DefaultChicoryMemoryProvider().get(instance)

        assertThat(adapter.wasmMemory).isSameInstanceAs(instance.memory(0))
    }

    @Test
    fun rejectsFunctionExportedAsMemory() {
        // (module (memory 1) (func (export "memory")))
        val wasm = "0061736d01000000010401600000030201000503010001070a01066d656d6f727900000a040102000b".hexToByteArray()
        val instance = Instance.builder(Parser.parse(wasm)).build()

        val failure = assertFailure { DefaultChicoryMemoryProvider().get(instance) }

        failure.isInstanceOf<IllegalStateException>()
    }

    @Test
    fun fdWriteUsesTheSameMemoryForVectorsDataAndResult() {
        // (module (memory 1) (memory (export "memory") 1))
        val wasm = "0061736d0100000005050200010001070a01066d656d6f72790201".hexToByteArray()
        val instance = Instance.builder(Parser.parse(wasm)).build()
        val output = TestSinkProvider()
        val memories = listOf(ChicoryMemoryAdapter(instance.memory(0)), ChicoryMemoryAdapter(instance.memory(1)))
        val vectorAddress = 8
        val bytesWrittenAddress = 16
        val dataAddress = 24
        // Both memories use the same addresses, but each buffer contains a different byte.
        memories.forEachIndexed { index, memory ->
            with(memory) {
                writeI32(vectorAddress, dataAddress)
                writeI32(vectorAddress + Int.SIZE_BYTES, 1)
                writeI8(dataAddress, ('a'.code + index).toByte())
            }
        }

        EmbedderHost { stdout = output }.use { host ->
            var calls = 0
            val fdWrite = ChicoryWasiPreview1Builder {
                this.host = host
                memoryProvider = { memories[calls++ % memories.size] }
            }.build().single { it.name() == "fd_write" }.handle()

            repeat(2) {
                fdWrite.apply(instance, 1, vectorAddress.toLong(), 1, bytesWrittenAddress.toLong())
            }

            assertThat(calls).isEqualTo(2)
            assertThat(output.readContent()).isEqualTo("ab")
            assertThat(memories.map { it.readI32(bytesWrittenAddress) }).containsExactly(1, 1)
        }
    }

    @Test
    fun customModuleNameAppliesToGeneratedFunctionsAndProcExit() {
        val moduleName = "custom_wasi"
        EmbedderHost {}.use { host ->
            val builder = ChicoryWasiPreview1Builder { this.host = host }

            val imports = builder.build(moduleName)

            assertThat(imports).all {
                prop("modules") { functions -> functions.map { it.module() }.distinct() }.containsExactly(moduleName)
                prop("names") { functions -> functions.map { it.name() } }.containsAtLeast("proc_exit", "fd_write")
            }
        }
    }
}
