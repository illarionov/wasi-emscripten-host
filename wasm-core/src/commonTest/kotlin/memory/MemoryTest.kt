/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasm.core.memory

import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.prop
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlin.test.Test

class MemoryTest {
    @Test
    fun unalignedShortUsesLittleEndian() {
        val memory = TestMemory(4).apply { fill(0) }
        val value = 0x80ff.toShort()

        memory.writeI16(1, value)

        assertThat(memory).all {
            prop(TestMemory::bytes).isEqualTo(byteArrayOf(0, -1, -128, 0))
            prop("decoded value") { it.readI16(1) }.isEqualTo(value)
        }
    }

    @Test
    fun copyUsesIndependentGuestAndArrayOffsets() {
        val memory = TestMemory(5).apply { fill(0) }
        val source = byteArrayOf(1, 2, 3, 4)
        val destination = ByteArray(6) { -1 }

        memory.write(2, source, offset = 1, size = 2)
        memory.read(2, destination, offset = 3, size = 2)

        assertThat(memory.bytes).isEqualTo(byteArrayOf(0, 0, 2, 3, 0))
        assertThat(destination).isEqualTo(byteArrayOf(-1, -1, -1, 2, 3, -1))
    }

    @Test
    fun emptySliceAtEndDoesNotAccessMemory() {
        val memory = TestMemory(0)
        val bytes = byteArrayOf(42)

        memory.read(0, bytes, offset = bytes.size)
        memory.write(0, bytes, offset = bytes.size)

        assertThat(bytes).isEqualTo(byteArrayOf(42))
    }

    @Test
    fun invalidArrayRangeIsRejectedBeforeCopying() {
        val memory = TestMemory(4).apply { fill(0) }
        val source = byteArrayOf(1, 2)

        val failure = assertFailure { memory.write(0, source, offset = 1, size = Int.MAX_VALUE) }

        failure.isInstanceOf(IllegalArgumentException::class)
        assertThat(memory.bytes).isEqualTo(ByteArray(4))
    }
}
