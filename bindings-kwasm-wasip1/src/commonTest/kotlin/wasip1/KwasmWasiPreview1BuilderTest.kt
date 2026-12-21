/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm.wasip1

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isSameInstanceAs
import assertk.assertions.isTrue
import assertk.assertions.prop
import at.released.weh.bindings.kwasm.exception.ProcExitException
import at.released.weh.host.EmbedderHost
import io.heapy.kwasm.ExecutionTrap
import io.heapy.kwasm.HostFunction
import io.heapy.kwasm.Linker
import io.heapy.kwasm.Store
import io.heapy.kwasm.Value
import io.heapy.kwasm.binary.FuncType
import io.heapy.kwasm.binary.Module
import io.heapy.kwasm.binary.ValType
import io.heapy.kwasm.wat.WatComposer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test

class KwasmWasiPreview1BuilderTest {
    @Test
    fun customImportSuppliesExitCode() {
        val wat = """
            (module
              (import "app" "status" (func (result i32)))
              (import "wasi_snapshot_preview1" "proc_exit" (func (param i32)))
              (func (export "_start") call 0 call 1))
        """.trimIndent()
        val module = Module.decode(WatComposer.compose(wat))
        val linker = Linker()
        linker.defineFunction("app", "status", FuncType(emptyList(), listOf(ValType.I32))) {
            yield()
            listOf(Value.I32(7))
        }

        EmbedderHost {}.use { host ->
            KwasmWasiPreview1Builder(host).install(linker, module)
            val store = Store()
            try {
                val instance = linker.instantiate(module, store)

                val failure = assertFailure { runBlocking { instance.invoke("_start") } }

                failure.isInstanceOf<ProcExitException>().prop(ProcExitException::exitCode).isEqualTo(7)
                assertThat(store.job.isActive).isTrue()
            } finally {
                store.cancel()
            }
        }
    }

    @Test
    fun cancellationOfSuspendingImportReachesCaller() {
        val failure = assertFailure {
            runWithOverride {
                yield()
                throw CancellationException("Guest cancelled")
            }
        }

        failure.isInstanceOf<CancellationException>()
    }

    @Test
    fun customHostFailureReachesCallerUnchanged() {
        val hostFailure = IllegalStateException("Host failure")

        val failure = assertFailure { runWithOverride { throw hostFailure } }

        failure.isSameInstanceAs(hostFailure)
    }

    @Test
    fun guestTrapIsDistinctFromHostFailure() {
        // A successful host call lets the guest reach the unreachable instruction.
        val failure = assertFailure { runWithOverride { listOf(Value.I32(0)) } }

        failure.isInstanceOf<ExecutionTrap>()
    }

    private fun runWithOverride(function: HostFunction) {
        val wat = """
            (module
              (import "wasi_snapshot_preview1" "sched_yield" (func (result i32)))
              (func (export "_start") call 0 drop unreachable))
        """.trimIndent()
        val module = Module.decode(WatComposer.compose(wat))
        val linker = Linker()
        val type = FuncType(emptyList(), listOf(ValType.I32))
        linker.defineFunction("wasi_snapshot_preview1", "sched_yield", type, function)

        EmbedderHost {}.use { host ->
            KwasmWasiPreview1Builder(host).install(linker, module)
            val store = Store()
            try {
                val instance = linker.instantiate(module, store)
                runBlocking { instance.invoke("_start") }
            } finally {
                store.cancel()
            }
        }
    }
}
