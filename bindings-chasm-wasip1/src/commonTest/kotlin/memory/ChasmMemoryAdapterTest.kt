/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.memory

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isZero
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.dsl.MemoryTypeBuilder
import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.memory.readBytes
import io.github.charlietap.chasm.embedding.memory.writeBytes
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import kotlin.test.AfterTest
import kotlin.test.Test

class ChasmMemoryAdapterTest {
    private val store = store()
    private val memory = memory(
        store,
        MemoryTypeBuilder().apply {
            limits {
                min = 1u
                max = 1u
            }
        }.build(),
    )
    private val adapter = StoreMemory(store, memory)

    @AfterTest
    fun tearDown() {
        dropStore(store)
    }

    @Test
    fun sinkConsumesOnlyRequestedBytesAcrossSegments() {
        val source = Buffer().apply {
            writeByte(0)
            write(PAYLOAD)
            writeByte(1)
            skip(1)
        }
        val sink = adapter.sink(START, START + PAYLOAD.size)

        sink.write(source, PAYLOAD.size.toLong())

        val written = readBytes(store, memory, ByteArray(PAYLOAD.size), START, PAYLOAD.size).expect("Read failed")
        assertThat(written).isEqualTo(PAYLOAD)
        assertThat(source.readByteArray()).isEqualTo(byteArrayOf(1))
    }

    @Test
    fun outOfBoundsWriteLeavesEarlierSegmentsUntouched() {
        val source = Buffer().apply { write(PAYLOAD) }
        // Only the final byte falls outside memory, so a per-segment check would be too late.
        val start = adapter.byteSize - PAYLOAD.size + 1
        val sink = adapter.sink(start, start + PAYLOAD.size)

        val failure = assertFailure { sink.write(source, PAYLOAD.size.toLong()) }

        failure.isInstanceOf(IllegalStateException::class)
        assertThat(source.size).isEqualTo(PAYLOAD.size.toLong())
        assertThat(adapter.readI32(start)).isZero()
    }

    @Test
    fun sourceAppendsToPartiallyFilledSegment() {
        writeBytes(store, memory, START, PAYLOAD).expect("Write failed")
        val source = adapter.source(START, START + PAYLOAD.size)
        val destination = Buffer().apply { writeByte(1) }

        val bytesRead = source.readAtMostTo(destination, PAYLOAD.size.toLong() + 1)

        assertThat(bytesRead).isEqualTo(PAYLOAD.size.toLong())
        assertThat(destination.readByteArray()).isEqualTo(byteArrayOf(1) + PAYLOAD)
    }

    @Test
    fun readsUnalignedLittleEndianLong() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, -1)
        writeBytes(store, memory, START, bytes).expect("Write failed")

        val value = adapter.readI64(START)

        assertThat(value).isEqualTo(0xff07060504030201uL.toLong())
    }

    private companion object {
        const val START = 3

        // Larger than one kotlinx.io segment.
        val PAYLOAD = ByteArray(20_000) { it.toByte() }
    }
}
