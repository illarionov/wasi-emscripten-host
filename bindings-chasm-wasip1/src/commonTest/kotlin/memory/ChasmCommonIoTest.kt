/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import arrow.core.right
import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.extracting
import assertk.assertions.index
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isSameInstanceAs
import assertk.assertions.isZero
import assertk.assertions.prop
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.test.fixtures.TestFileSystem
import at.released.weh.filesystem.test.fixtures.stdio.TestSinkProvider
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.preview1.type.Ciovec
import at.released.weh.wasi.preview1.type.Iovec
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.dsl.functionImport
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import kotlin.test.Test

class ChasmCommonIoTest {
    @Test
    fun sharedImportsReuseHandlersOnlyForTheCurrentMemory() {
        val fs = TestFileSystem()
        val calls = mutableListOf<GuestCall>()

        runGuests(0, 0, 1, 0) { caller, _ ->
            val previous = caller.readI32(0)
            calls += GuestCall(caller.wasiReader(fs), caller.wasiWriter(fs), previous)
            caller.writeI32(0, previous + 1)
        }

        assertThat(calls).all {
            index(1).all {
                prop(GuestCall::reader).isSameInstanceAs(calls[0].reader)
                prop(GuestCall::writer).isSameInstanceAs(calls[0].writer)
            }
            // The second guest starts with zero. Returning to the first guest resumes its own counter.
            extracting(GuestCall::previousValue).containsExactly(0, 1, 0, 2)
        }
    }

    @Test
    fun shortReadAfterGrowthLeavesTailUntouched() = withCallerMemory { memory, grow ->
        EmbedderHost { stdin = TestSourceProvider("abcd") }.use { host ->
            val reader = memory.wasiReader(host.fileSystem)
            val lastByte = memory.byteSize - 1
            grow()
            memory.write(lastByte, "....".encodeToByteArray(), 0, 4)
            val destinations = listOf(
                Iovec(8, 2),
                Iovec(memory.byteSize, 0),
                Iovec(lastByte, 4),
            )

            val transferred = reader.read(0, CurrentPosition, destinations)

            assertThat(transferred).isEqualTo(4UL.right())
            // The second non-empty buffer crosses the old page boundary. Only two bytes remain.
            assertThat(destinations).extracting(memory::text).containsExactly("ab", "", "cd..")
        }
    }

    @Test
    fun invalidLastVectorDoesNotConsumeInput() = withCallerMemory { memory, _ ->
        EmbedderHost { stdin = TestSourceProvider("a") }.use { host ->
            val reader = memory.wasiReader(host.fileSystem)
            val valid = Iovec(0, 1)
            val pastEnd = Iovec(memory.byteSize, 1)

            val failure = assertFailure { reader.read(0, CurrentPosition, listOf(valid, pastEnd)) }

            failure.isInstanceOf(IllegalStateException::class)
            assertThat(memory.readI8(0)).isZero()

            val retry = reader.read(0, CurrentPosition, listOf(valid))

            assertThat(retry).isEqualTo(1UL.right())
            assertThat(memory.text(valid)).isEqualTo("a")
        }
    }

    @Test
    fun writesInVectorOrder() = withCallerMemory { memory, _ ->
        val output = TestSinkProvider()
        EmbedderHost { stdout = output }.use { host ->
            val writer = memory.wasiWriter(host.fileSystem)
            memory.write(10, "ab.cd".encodeToByteArray(), 0, 5)
            val sources = listOf(Ciovec(13, 2), Ciovec(10, 2))

            val transferred = writer.write(1, CurrentPosition, sources)

            assertThat(transferred).isEqualTo(4UL.right())
            assertThat(output.readContent()).isEqualTo("cdab")
        }
    }

    private class GuestCall(
        val reader: ChasmWasiMemoryReader,
        val writer: ChasmWasiMemoryWriter,
        val previousValue: Int,
    )
}

internal fun CallerMemory.text(vector: Iovec): String =
    memory.read(ByteArray(vector.bufLen), vector.buf, vector.bufLen).decodeToString()

internal fun withCallerMemory(block: (CallerMemory, grow: () -> Unit) -> Unit) = runGuests(0, block = block)

// Each guest has its own linear memory but uses the same host imports.
private fun runGuests(vararg calls: Int, block: (CallerMemory, grow: () -> Unit) -> Unit) {
    val store = store()
    try {
        val provider = ChasmMemoryProvider(store, null)
        val test = functionImport(store) {
            moduleName = "env"
            entityName = "test"
            type {}
            reference { _, _ ->
                val caller = provider.forCaller() as CallerMemory
                block(caller) { caller.grow(1) }
            }
        }
        val module = module(TEST_MODULE).expect("Cannot decode test module")
        val guests = List(calls.max() + 1) {
            instance(store, module, listOf(test)).expect("Cannot instantiate test module")
        }
        for (index in calls) {
            invoke(store, guests[index], "run").expect("Cannot invoke test")
        }
    } finally {
        dropStore(store)
    }
}

// (module (import "env" "test" (func $test)) (memory 1 2) (func (export "run") call $test))
private val TEST_MODULE = (
    "0061736d01000000010401600000020c0103656e76047465737400000302" +
            "01000504010101020707010372756e00010a0601040010000b"
    ).hexToByteArray()
