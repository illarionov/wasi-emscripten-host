/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.fallocate

import arrow.core.left
import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.error.NoSpace
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import kotlin.test.Test

private const val NEW_FILE_SIZE = 20L

class WriteLastByteAfterPreallocationTest {
    @Test
    fun extending_a_preallocated_file_should_write_one_zero_at_the_last_offset() {
        val result = writeLastByteAfterPreallocation(NEW_FILE_SIZE) { position, buffers ->
            assertThat(position).isEqualTo(NEW_FILE_SIZE - 1)
            assertThat(buffers).isEqualTo(listOf(FileSystemByteBuffer(byteArrayOf(0))))
            1UL.right()
        }
        assertThat(result).isEqualTo(Unit.right())
    }

    @Test
    fun a_zero_byte_write_should_fail_even_after_successful_preallocation() {
        val result = writeLastByteAfterPreallocation(NEW_FILE_SIZE) { _, _ -> 0UL.right() }
        assertThat(result.leftOrNull()?.errno).isEqualTo(IO)
    }

    @Test
    fun a_failed_write_should_preserve_the_original_error() {
        val error = NoSpace("No space left")
        val result = writeLastByteAfterPreallocation(NEW_FILE_SIZE) { _, _ -> error.left() }
        assertThat(result.leftOrNull()).isEqualTo(error)
    }
}
