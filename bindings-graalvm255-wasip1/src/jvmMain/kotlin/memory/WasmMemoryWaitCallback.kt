/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import at.released.weh.bindings.graalvm255.memory.SharedMemoryWaiterListStore.AtomicsWaitResult
import at.released.weh.common.api.Logger
import org.graalvm.wasm.memory.WasmMemory
import java.lang.invoke.VarHandle
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

/**
 * Сallback to be called from the GraalVM Wasm runtime when atomic_wait64 / atomic_wait32 Wasm functions are executed.
 *
 * Suspends the calling thread if the memory pointed to by addr is equal to expectedValue until a notification
 * is received from [WasmMemoryNotifyCallback], or until the timeout expires.
 *
 * @see <a
 *   href="https://github.com/WebAssembly/threads/blob/main/proposals/threads/Overview.md#wait-and-notify-operators"
 * >WebAssembly wait and notify operators</a>
 *
 */
internal class WasmMemoryWaitCallback(
    logger: Logger,
) {
    private val logger = logger.withTag("WasmMemoryWaitCallback")

    fun execute(arguments: Array<Any>): Any {
        val wasmMemory = arguments[0] as WasmMemory
        val addr = arguments[1] as Long
        val expectedValue = arguments[2] as Long
        val timeout = arguments[3] as Long
        val is64 = arguments[4] as Boolean
        logger.v {
            "execute(): ${"0x" + addr.toString(16)} ${"0x" + expectedValue.toString(16)} " +
                    "$timeout ns, is64: $is64"
        }

        val list = SharedMemoryWaiterListStore.getOrCreate(wasmMemory, addr)
        list.withCriticalSection {
            if (is64) {
                val longValue = memoryLibrary.atomic_load_i64(wasmMemory, null, addr)
                acquireFence()
                if (longValue != expectedValue) {
                    logger.v { "AtomicsWaitResult.NOT_EQUAL" }
                    return AtomicsWaitResult.NOT_EQUAL.id
                }
            } else {
                val intValue = memoryLibrary.atomic_load_i32(wasmMemory, null, addr)
                acquireFence()
                if (intValue.toLong() != expectedValue) {
                    logger.v { "AtomicsWaitResult.NOT_EQUAL" }
                    return AtomicsWaitResult.NOT_EQUAL.id
                }
            }
            logger.v { "list.suspend()" }
            return list.suspend(if (timeout < 0) Duration.INFINITE else timeout.nanoseconds).id
        }
    }

    @Suppress("NewApi")
    private fun acquireFence() {
        // Min API 33
        VarHandle.acquireFence()
    }

    class WasmInterruptedException(ie: Throwable) : RuntimeException(ie)
}
