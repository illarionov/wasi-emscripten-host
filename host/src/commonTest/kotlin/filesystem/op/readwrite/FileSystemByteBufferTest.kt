/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readwrite

import assertk.all
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.prop
import assertk.tableOf
import kotlin.test.Test

class FileSystemByteBufferTest {
    @Test
    fun `accepts an empty range at the end of the backing array`() {
        val buffer = FileSystemByteBuffer(ByteArray(4), offset = 4, length = 0)

        assertThat(buffer).all {
            prop(FileSystemByteBuffer::offset).isEqualTo(4)
            prop(FileSystemByteBuffer::length).isEqualTo(0)
        }
    }

    @Test
    fun `rejects negative or out of bounds ranges without integer overflow`() {
        val backing = ByteArray(8)
        tableOf("offset", "length")
            .row(1, -1)
            .row(7, 2)
            .row(1, Int.MAX_VALUE)
            .forAll { offset, length ->
                assertFailure {
                    FileSystemByteBuffer(backing, offset = offset, length = length)
                }.isInstanceOf<IllegalArgumentException>()
            }
    }
}
