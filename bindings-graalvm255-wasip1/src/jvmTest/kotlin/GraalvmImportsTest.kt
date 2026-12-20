/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder
import at.released.weh.filesystem.FileSystem
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.io.ByteSequence
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.graalvm.polyglot.proxy.ProxyObject
import kotlin.test.AfterTest
import kotlin.test.Test

class GraalvmImportsTest {
    private val context = Context.create("wasm")
    private val host = EmbedderHost { }

    @AfterTest
    fun tearDown() {
        context.close()
        host.close()
    }

    @Test
    fun duplicateImportsShareOneFunctionPerInstance() {
        val module = compile(COUNTER)
        val created = mutableListOf<String>()
        val wasi = GraalvmWasiPreview1Builder(host) {
            imports("app") {
                function("increment") { memory ->
                    created += "increment"
                    ProxyExecutable { args ->
                        val address = args.single().asInt()
                        val next = memory.readI32(address) + 1
                        memory.writeI32(address, next)
                        next
                    }
                }
                function("unused") { error("Guest does not import unused") }
            }
        }

        // Each start section calls the first import before newInstance returns.
        val first = wasi.instantiate(context, module).getMember("exports")
        val second = wasi.instantiate(context, module).getMember("exports")

        assertThat(created).containsExactly("increment", "increment")

        // The other import uses the same counter, but the next instance starts with its own memory.
        val counts = listOf(first, first, second).map { it.invokeMember("next").asInt() }

        assertThat(counts).containsExactly(2, 3, 2)
    }

    @Test
    fun hostProxyAndWasmExportsCanSupplyDifferentModules() {
        val provider = compile(PROVIDER).newInstance().getMember("exports")
        val proxy = ProxyObject.fromMap(mapOf("number" to ProxyExecutable { 21 }))
        val wasi = GraalvmWasiPreview1Builder(host) {
            imports("math", GraalvmHostModule(provider))
            imports("app", GraalvmHostModule(proxy))
        }

        val instance = wasi.instantiate(context, compile(CONSUMER))
        val result = instance.getMember("exports").invokeMember("run").asInt()

        assertThat(result).isEqualTo(42)
    }

    @Test
    fun anotherModuleCanRegisterAHostCallbackInTheGuestsTable() {
        val guest = compile(TABLE_OWNER).newInstance().getMember("exports")
        val wasi = GraalvmWasiPreview1Builder(host) {
            imports("guest", GraalvmHostModule(guest))
            imports("app") {
                function("double") { ProxyExecutable { args -> 2 * args.single().asInt() } }
            }
        }

        // The helper installs a typed wrapper. The original guest only knows its table index.
        val helper = wasi.instantiate(context, compile(REGISTER_CALLBACK))
        val index = helper.getMember("exports").invokeMember("register").asInt()
        val result = guest.invokeMember("call", index, 21).asInt()

        assertThat(result).isEqualTo(42)
    }

    @Test
    fun unusedWasiImportsDoNotInitializeFileIo() {
        val noFileAccess = object : EmbedderHost by host {
            override val fileSystem: FileSystem get() = error("Unexpected file system access")
        }
        val wasi = GraalvmWasiPreview1Builder(noFileAccess)
        val module = compile(WASI_ONLY)

        val instance = wasi.instantiate(context, module)
        val result = instance.getMember("exports").invokeMember("run").asInt()

        assertThat(result).isEqualTo(0)
    }

    @Test
    fun duplicateHostFunctionsAreRejectedAtRegistration() {
        val failure = assertFailure {
            GraalvmHostModule.create {
                function("log") { ProxyExecutable { 0 } }
                function("log") { ProxyExecutable { 1 } }
            }
        }

        failure.isInstanceOf<IllegalArgumentException>()
    }

    private fun compile(bytes: ByteArray): Value {
        val source = Source.newBuilder("wasm", ByteSequence.create(bytes), "guest").build()
        return context.eval(source)
    }

    private companion object {
        // Compiled with wat2wasm
        // (module
        //   (import "app" "increment" (func $first (param i32) (result i32)))
        //   (import "app" "increment" (func $second (param i32) (result i32)))
        //   (memory 1)
        //   (func $init (drop (call $first (i32.const 8))))
        //   (start $init)
        //   (func (export "next") (result i32) (call $second (i32.const 8))))
        val COUNTER = (
            "0061736d01000000010d0360017f017f6000006000017f0221020361707009696e6372656d656e74" +
                    "00000361707009696e6372656d656e74000003030201020503010001070801046e65787400030801" +
                    "020a10020700410810001a0b0600410810010b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module
        //   (func (export "double") (param i32) (result i32) (i32.mul (local.get 0) (i32.const 2))))
        val PROVIDER = (
            "0061736d0100000001060160017f017f03020100070a0106646f75626c6500000a09010700200041" +
                    "026c0b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module
        //   (import "app" "number" (func $number (result i32)))
        //   (import "math" "double" (func $double (param i32) (result i32)))
        //   (func (export "run") (result i32) (call $double (call $number))))
        val CONSUMER = (
            "0061736d01000000010a026000017f60017f017f021c0203617070066e756d6265720000046d6174" +
                    "6806646f75626c650001030201000707010372756e00020a08010600100010010b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module
        //   (type $callback (func (param i32) (result i32)))
        //   (table (export "callbacks") 1 funcref)
        //   (func (export "call") (param i32 i32) (result i32)
        //     (call_indirect (type $callback) (local.get 1) (local.get 0))))
        val TABLE_OWNER = (
            "0061736d01000000010c0260017f017f60027f7f017f030201010404017000010714020963616c6c" +
                    "6261636b7301000463616c6c00000a0b010900200120001100000b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module
        //   (import "guest" "callbacks" (table 0 funcref))
        //   (import "app" "double" (func $double (param i32) (result i32)))
        //   (func $callback (param i32) (result i32) (call $double (local.get 0)))
        //   (elem declare func $callback)
        //   (func (export "register") (result i32) (table.grow (ref.func $callback) (i32.const 1))))
        val REGISTER_CALLBACK = (
            "0061736d01000000010a0260017f017f6000017f0222020567756573740963616c6c6261636b7301" +
                    "7000000361707006646f75626c6500000303020001070c0108726567697374657200020905010300" +
                    "01010a12020600200010000b0900d2014101fc0f000b"
            ).hexToByteArray()

        // Compiled with wat2wasm
        // (module
        //   (import "wasi_snapshot_preview1" "args_sizes_get" (func $sizes (param i32 i32) (result i32)))
        //   (memory 1)
        //   (func (export "run") (result i32) (call $sizes (i32.const 0) (i32.const 4))))
        val WASI_ONLY = (
            "0061736d01000000010b0260027f7f017f6000017f02290116776173695f736e617073686f745f70" +
                    "726576696577310e617267735f73697a65735f67657400000302010105030100010707010372756e" +
                    "00010a0a0108004100410410000b"
            ).hexToByteArray()
    }
}
