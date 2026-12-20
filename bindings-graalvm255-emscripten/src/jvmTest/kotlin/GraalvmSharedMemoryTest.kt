/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.io.ByteSequence
import org.graalvm.polyglot.proxy.ProxyExecutable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.test.AfterTest
import kotlin.test.Test

class GraalvmSharedMemoryTest {
    private val host = EmbedderHost { }
    private val mainContext = createContext()
    private val workerContext = createContext()
    private val source = Source.newBuilder("wasm", ByteSequence.create(GUEST), "shared").build()
    private val installer = GraalvmHostFunctionInstaller.Builder(mainContext, host).build()

    @AfterTest
    fun tearDown() {
        workerContext.close()
        mainContext.close()
        host.close()
    }

    @Test
    fun workerCanReadTheMainInstancesMemory() {
        installer.instantiate(mainContext.eval(source)).use { main ->
            val worker = main.getWorkerThreadInstaller(workerContext)
            worker.instantiate(workerContext.eval(source)).use { child ->
                main.instance.getMember("exports").invokeMember("store", 42)

                val value = child.instance.getMember("exports").invokeMember("load").asInt()

                assertThat(value).isEqualTo(42)
            }
        }
    }

    @Test
    fun atomicWaitUsesTheByteAddressAndReturnsTheWasmStatusCode() {
        installer.instantiate(mainContext.eval(source)).use { environment ->
            val exports = environment.instance.getMember("exports")
            exports.invokeMember("store", 42)

            // Only a matching value can time out. A mismatch should return immediately.
            val mismatch = exports.invokeMember("wait", 0, 0L).asInt()
            val timeout = exports.invokeMember("wait", 42, 0L).asInt()

            assertThat(listOf(mismatch, timeout)).containsExactly(NOT_EQUAL, TIMED_OUT)
        }
    }

    @Test
    fun workerStillReceivesNotificationsAfterAnotherInstanceIsCreated() {
        val module = mainContext.eval(source)
        installer.instantiate(module).use { main ->
            val worker = main.getWorkerThreadInstaller(workerContext)
            val exports = main.instance.getMember("exports")
            installer.instantiate(module).close()

            val waitResult = CompletableFuture.supplyAsync {
                worker.instantiate(workerContext.eval(source)).use { child ->
                    child.instance.getMember("exports").invokeMember("wait", 0, WAIT_TIMEOUT_NS).asInt()
                }
            }.orTimeout(10, SECONDS)

            // An early notification is lost. Retry until the worker is waiting or its wait has timed out.
            while (!waitResult.isDone && exports.invokeMember("notify").asInt() == 0) {
                Thread.yield()
            }

            assertThat(waitResult.get()).isEqualTo(OK)
        }
    }

    @Test
    fun workersCreateTheirOwnCallbacksForSharedMemory() {
        val source = Source.newBuilder("wasm", ByteSequence.create(CALLBACK), "callback").build()
        val installer = GraalvmHostFunctionInstaller(mainContext, host) {
            imports("app") {
                function("add") { memory ->
                    var calls = 0
                    ProxyExecutable { args ->
                        val address = args.single().asInt()
                        calls++
                        val total = memory.readI32(address) + calls
                        memory.writeI32(address, total)
                        total
                    }
                }
            }
        }

        installer.instantiate(mainContext.eval(source)).use { main ->
            val worker = main.getWorkerThreadInstaller(workerContext)
            worker.instantiate(workerContext.eval(source)).use { child ->
                // Both callbacks update the same cell. Each starts with a private call count of zero.
                val results = listOf(main, child, main).map {
                    it.instance.getMember("exports").invokeMember("add").asInt()
                }

                assertThat(results).containsExactly(1, 2, 4)
            }
        }
    }

    private fun createContext(): Context = Context.newBuilder("wasm")
        .allowExperimentalOptions(true)
        .option("wasm.Threads", "true")
        .option("wasm.UseUnsafeMemory", "true")
        .build()

    private companion object {
        const val WAIT_TIMEOUT_NS = 5_000_000_000L
        const val OK = 0
        const val NOT_EQUAL = 1
        const val TIMED_OUT = 2

        // Compiled with wat2wasm --enable-threads
        // (module
        //   (import "env" "memory" (memory 1 2 shared))
        //   (import "app" "add" (func $add (param i32) (result i32)))
        //   (func (export "add") (result i32) (call $add (i32.const 8))))
        val CALLBACK = (
            "0061736d01000000010a0260017f017f6000017f021a0203656e76066d656d6f7279020301020361" +
                    "7070036164640000030201010707010361646400010a08010600410810000b"
            ).hexToByteArray()

        // Compiled with wat2wasm --enable-threads
        // (module
        //   (import "env" "memory" (memory 1 2 shared))
        //   (func (export "store") (param i32) (i32.atomic.store (i32.const 8) (local.get 0)))
        //   (func (export "load") (result i32) (i32.atomic.load (i32.const 8)))
        //   (func (export "wait") (param i32 i64) (result i32)
        //     (memory.atomic.wait32 (i32.const 8) (local.get 0) (local.get 1)))
        //   (func (export "notify") (result i32)
        //     (memory.atomic.notify (i32.const 8) (i32.const 1))))
        val GUEST = (
            "0061736d01000000010f0360017f006000017f60027f7e017f02100103656e76066d656d6f727902" +
                    "030102030504000102010720040573746f72650000046c6f6164000104776169740002066e6f7469" +
                    "667900030a2d040a0041082000fe1702000b08004108fe1002000b0c00410820002001fe0102000b" +
                    "0a0041084101fe0002000b"
            ).hexToByteArray()
    }
}
