/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import arrow.core.getOrElse
import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.wasi.preview1.type.Errno
import at.released.weh.wasm.core.memory.WASM_MEMORY_PAGE_SIZE
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlinx.io.bytestring.encodeToByteString
import kotlin.test.Test

class WasiPathExtTest {
    @Test
    fun guestCanReuseMemoryAfterPassingAPath() {
        val path = "dir/файл-🌱"
        val bytes = path.encodeToByteArray()
        val address = 3
        val memory = TestMemory(address + bytes.size).apply { write(address, bytes) }

        val snapshot = memory.readPathString(address, bytes.size).getOrElse { error(it) }
        memory.fill(0)

        assertThat(snapshot).all {
            prop("decoded path") { it.toString() }.isEqualTo(path)
            prop(VirtualPath::utf8Bytes).isEqualTo(path.encodeToByteString())
        }
    }

    @Test
    fun malformedGuestBytesAreRejected() {
        val memory = TestMemory(3).apply { write(0, byteArrayOf(97, -1, 98)) }

        val result = memory.readPathString(0, memory.size)

        assertThat(result.leftOrNull()).isEqualTo(Errno.INVAL)
    }

    @Test
    fun literalReplacementCharacterIsValid() {
        val expected = "a\uFFFDb"
        val bytes = expected.encodeToByteArray()
        val memory = TestMemory(bytes.size).apply { write(0, bytes) }

        val path = memory.readPathString(0, memory.size).getOrElse { error(it) }

        assertThat(path).all {
            prop("decoded path") { it.toString() }.isEqualTo(expected)
            prop(VirtualPath::utf8Bytes).isEqualTo(expected.encodeToByteString())
        }
    }

    @Test
    fun emptyAndNullContainingPathsAreInvalid() {
        val memory = TestMemory(3).apply { write(0, byteArrayOf(97, 0, 98)) }

        val empty = memory.readPathString(0, 0)
        val embeddedNull = memory.readPathString(0, memory.size)

        assertThat(empty.leftOrNull()).isEqualTo(Errno.INVAL)
        assertThat(embeddedNull.leftOrNull()).isEqualTo(Errno.INVAL)
    }

    @Test
    fun largePathOutsideGuestMemoryIsRejectedBeforeBulkRead() {
        val memory = object : TestMemory(8) {
            override fun read(addr: Int, destination: ByteArray, offset: Int, size: Int) {
                error("Unexpected bulk read")
            }
        }

        val result = memory.readPathString(0, WASM_MEMORY_PAGE_SIZE.toInt() + 1)

        assertThat(result.leftOrNull()).isEqualTo(Errno.FAULT)
    }

    @Test
    fun aPageIsNotAPathLengthLimit() {
        val length = WASM_MEMORY_PAGE_SIZE.toInt() + 1
        val memory = TestMemory(length).apply { fill('a'.code.toByte()) }

        val path = memory.readPathString(0, length).getOrElse { error(it) }

        assertThat(path.utf8SizeBytes).isEqualTo(length)
    }
}
