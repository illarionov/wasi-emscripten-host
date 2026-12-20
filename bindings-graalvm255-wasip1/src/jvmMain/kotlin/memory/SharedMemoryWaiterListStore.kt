/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import at.released.weh.bindings.graalvm255.memory.WasmMemoryWaitCallback.WasmInterruptedException
import org.graalvm.wasm.memory.WasmMemory
import java.util.WeakHashMap
import java.util.concurrent.locks.Condition
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration

// GraalWasm installs atomic callbacks per context. Several instances in a context may use different
// memories, and workers in other contexts may share one of them. Match waiters by memory and byte
// address. Weak keys allow a memory to be collected after its last instance has gone away.
internal object SharedMemoryWaiterListStore {
    private val waiterLists = WeakHashMap<WasmMemory, MutableMap<Long, WaiterListRecord>>()

    @Synchronized
    fun getOrCreate(memory: WasmMemory, address: Long): WaiterListRecord {
        val lists = waiterLists.getOrPut(memory) { mutableMapOf() }
        return lists.getOrPut(address) { WaiterListRecord() }
    }

    @Synchronized
    fun find(memory: WasmMemory, address: Long): WaiterListRecord? = waiterLists[memory]?.get(address)

    class WaiterListRecord {
        private val waiters = ArrayDeque<WaiterRecord>()
        private val criticalSession = ReentrantLock()
        private val waitCondition: Condition = criticalSession.newCondition()

        inline fun <R : Any> withCriticalSection(block: () -> R): R {
            check(!criticalSession.isHeldByCurrentThread)
            return criticalSession.withLock(block)
        }

        fun suspend(
            timeout: Duration,
        ): AtomicsWaitResult {
            check(criticalSession.isHeldByCurrentThread)

            val waiterRecord = WaiterRecord()
            waiters.add(waiterRecord)

            val finiteTimeout = timeout.isFinite()
            var nanosRemaining = if (finiteTimeout) {
                timeout.inWholeNanoseconds
            } else {
                0L
            }

            try {
                while (true) {
                    if (waiterRecord.notified) {
                        return AtomicsWaitResult.OK
                    }
                    if (finiteTimeout) {
                        nanosRemaining = waitCondition.awaitNanos(nanosRemaining)
                        if (nanosRemaining <= 0 && !waiterRecord.notified) {
                            return AtomicsWaitResult.TIMED_OUT
                        }
                    } else {
                        waitCondition.await()
                    }
                }
            } catch (ie: InterruptedException) {
                throw WasmInterruptedException(ie)
            } finally {
                waiters.remove(waiterRecord)
            }
        }

        fun notifyWaiters(count: Int): Int = withCriticalSection {
            // WebAssembly interprets count as unsigned. A negative Int covers the whole queue.
            val notified = if (count < 0) waiters.size else count.coerceAtMost(waiters.size)
            repeat(notified) {
                waiters.removeFirst().notified = true
            }
            if (notified > 0) {
                waitCondition.signalAll()
            }
            notified
        }
    }

    private class WaiterRecord {
        var notified = false
    }

    enum class AtomicsWaitResult(val id: Int) {
        OK(0),
        NOT_EQUAL(1),
        TIMED_OUT(2),
    }
}
