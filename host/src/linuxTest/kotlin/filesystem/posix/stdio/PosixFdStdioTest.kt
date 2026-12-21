/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.stdio

import arrow.core.right
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import at.released.weh.filesystem.internal.fdresource.stdio.transferTo
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.posix.NativeFileFd
import kotlinx.io.IOException
import platform.posix.O_RDONLY
import platform.posix.close
import platform.posix.open
import kotlin.test.Test

class PosixFdStdioTest {
    @Test
    fun nativeEofLeavesTheDestinationUntouched() = withReadOnlyDescriptor { fd ->
        val destination = byteArrayOf(1, 2, 3)
        val buffer = FileSystemByteBuffer(destination, offset = 1, length = 2)

        val read = PosixFdSource.create(fd).use { it.transferTo(listOf(buffer)) }

        assertThat(read).isEqualTo(0UL.right())
        assertThat(destination).isEqualTo(byteArrayOf(1, 2, 3))
    }

    @Test
    fun nativeWriteReportsAnErrorOnAReadOnlyDescriptor() = withReadOnlyDescriptor { fd ->
        PosixFdSink.create(fd).use { sink ->
            val failure = assertFailure { sink.writeFromByteArray(byteArrayOf(1, 2), 1, 2) }

            failure.isInstanceOf<IOException>()
        }
    }

    private fun withReadOnlyDescriptor(block: (NativeFileFd) -> Unit) {
        val fd = open("/dev/null", O_RDONLY)
        check(fd >= 0) { "Cannot open /dev/null" }
        try {
            block(NativeFileFd(fd))
        } finally {
            close(fd)
        }
    }
}
