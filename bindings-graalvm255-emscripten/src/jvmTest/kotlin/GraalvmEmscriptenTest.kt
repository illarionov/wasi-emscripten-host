/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isZero
import at.released.weh.bindings.graalvm255.memory.MemorySource
import at.released.weh.bindings.graalvm255.memory.MemorySpec
import at.released.weh.host.CommandArgsProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.memory.Pages
import at.released.weh.wasm.core.memory.WASM_MEMORY_PAGE_SIZE
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.io.ByteSequence
import kotlin.test.AfterTest
import kotlin.test.Test

class GraalvmEmscriptenTest {
    private val context = Context.create("wasm")
    private val host = EmbedderHost {
        commandArgs = CommandArgsProvider { listOf("hello") }
    }
    private val installer = GraalvmHostFunctionInstaller(context) { host = this@GraalvmEmscriptenTest.host }
    private val module = context.eval(Source.newBuilder("wasm", ByteSequence.create(GUEST), "guest").build())

    @AfterTest
    fun tearDown() {
        context.close()
        host.close()
    }

    @Test
    fun envAndWasiShareImportedMemoryAfterGrowth() {
        installer.instantiate(module).use { environment ->
            val exports = environment.instance.getMember("exports")

            // The constructor grows memory through env, then asks WASI to write into the new page.
            environment.emscriptenRuntime.initMainThread()
            val argumentCount = exports.invokeMember("main").asInt()

            assertThat(argumentCount).isEqualTo(1)
        }
    }

    @Test
    fun respectsCustomMemoryLimits() {
        val fixedSize = MemorySpec {
            minSize = Pages(1)
            maxSize = Pages(1)
        }
        installer.instantiate(module, memorySource = MemorySource.NewMemory(fixedSize)).use { environment ->
            val exports = environment.instance.getMember("exports")
            val requestedBytes = WASM_MEMORY_PAGE_SIZE.toInt() + 1

            val growthResult = exports.invokeMember("grow", requestedBytes).asInt()

            assertThat(growthResult).isZero()
            assertThat(exports.invokeMember("pages").asInt()).isEqualTo(1)
        }
    }

    private companion object {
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
