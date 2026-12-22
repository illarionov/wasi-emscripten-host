/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.emcripten.runtime.include

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlin.test.Test

class StructFlockTest {
    @Test
    fun unpackSkipsPaddingBeforeTheFirstLong() {
        val address = 1
        val memory = TestMemory(33).apply {
            writeI16(address, 2)
            writeI16(address + 2, 1)
            // Leave the four padding bytes filled with the test memory marker.
            writeI64(address + 8, 1L shl 34)
            writeI64(address + 16, -100L)
            writeI32(address + 24, 123)
        }

        val lock = StructFlock.unpack(memory, address)

        assertThat(lock).isEqualTo(StructFlock(2, 1, 1L shl 34, -100L, 123))
    }
}
