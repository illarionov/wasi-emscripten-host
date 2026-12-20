/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import assertk.all
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import at.released.weh.bindings.graalvm255.memory.MemorySource
import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder
import at.released.weh.host.CommandArgsProvider
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.io.ByteSequence
import java.nio.ByteOrder.LITTLE_ENDIAN
import kotlin.test.AfterTest
import kotlin.test.Test

class GraalvmWasiPreview1Test {
    private val context = Context.create("wasm")
    private val host = EmbedderHost {
        commandArgs = CommandArgsProvider { listOf("hello", "world") }
    }
    private val wasi = GraalvmWasiPreview1Builder().setHost(host)

    @AfterTest
    fun tearDown() {
        context.close()
        host.close()
    }

    @Test
    fun startFunctionCanCallWasiBeforeInstantiationReturns() {
        val module = compile(START_MODULE)

        // The start section asks WASI to write argc into private memory.
        val instance = wasi.instantiate(context, module)
        val argumentCount = instance.getMember("exports").invokeMember("argc").asInt()

        assertThat(argumentCount).isEqualTo(2)
    }

    @Test
    fun repeatedInstantiationKeepsTheMemoriesSeparate() {
        val module = compile(IMPORT_MODULE)
        val first = wasi.instantiate(context, module).getMember("exports")
        val second = wasi.instantiate(context, module).getMember("exports")

        // An import created for the first instance must still write to its memory.
        first.invokeMember("readArgs")

        assertThat(listOf(first, second).map { it.invokeMember("argc").asInt() }).containsExactly(2, 0)
    }

    @Test
    fun usesMemoryFromAnotherInstanceWithoutReexportingIt() {
        val provider = compile(PROVIDER_MODULE).newInstance()
        val sharedBuffer = provider.getMember("exports").getMember("buffer")
        wasi.memorySource = MemorySource.ExistingMemory(sharedBuffer)
        val guest = wasi.instantiate(context, compile(IMPORT_MODULE))

        guest.getMember("exports").invokeMember("readArgs")

        // Each argument needs one extra byte for its trailing zero.
        assertThat(sharedBuffer).all {
            prop("argc") { it.readBufferInt(LITTLE_ENDIAN, 0) }.isEqualTo(2)
            prop("argument bytes") { it.readBufferInt(LITTLE_ENDIAN, 4) }.isEqualTo(12)
        }
    }

    private fun compile(bytes: ByteArray): Value {
        val source = Source.newBuilder("wasm", ByteSequence.create(bytes), "guest").build()
        return context.eval(source)
    }

    private companion object {
        // Compiled with wat2wasm
        // (module
        //   (import "wasi_snapshot_preview1" "args_sizes_get" (func $sizes (param i32 i32) (result i32)))
        //   (memory 1)
        //   (func $init (drop (call $sizes (i32.const 0) (i32.const 4))))
        //   (start $init)
        //   (func (export "argc") (result i32) (i32.load (i32.const 0))))
        val START_MODULE = (
            "0061736d01000000010e0360027f7f017f6000006000017f02290116776173695f736e617073686f" +
                    "745f70726576696577310e617267735f73697a65735f676574000003030201020503010001070801" +
                    "046172676300020801010a130209004100410410001a0b070041002802000b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module
        //   (import "wasi_snapshot_preview1" "args_sizes_get" (func $sizes (param i32 i32) (result i32)))
        //   (import "storage" "bytes" (memory 1 3))
        //   (func (export "readArgs") (drop (call $sizes (i32.const 0) (i32.const 4))))
        //   (func (export "argc") (result i32) (i32.load (i32.const 0))))
        val IMPORT_MODULE = (
            "0061736d01000000010e0360027f7f017f6000006000017f023b0216776173695f736e617073686f" +
                    "745f70726576696577310e617267735f73697a65735f67657400000773746f726167650562797465" +
                    "730201010303030201020713020872656164417267730001046172676300020a1302090041004104" +
                    "10001a0b070041002802000b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module (memory (export "buffer") 1 3))
        val PROVIDER_MODULE = "0061736d01000000050401010103070a01066275666665720200".hexToByteArray()
    }
}
