/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.poll

import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.internal.fdresource.stdio.ByteArrayStdioSource
import at.released.weh.filesystem.model.FileSystemErrno.AGAIN
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.stdio.InputStreamSourceProvider
import at.released.weh.filesystem.stdio.StdioPollEvent
import kotlinx.io.Buffer
import java.io.IOException
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.test.Test
import kotlin.test.fail

class JvmPollTest {
    @Test
    fun polling_an_open_pipe_should_report_available_bytes_without_hangup() {
        val input = PipedInputStream()
        PipedOutputStream(input).use { output ->
            InputStreamSourceProvider { input }.open().use { source ->
                // The same pipe can alternate between waiting and readable input.
                repeat(2) {
                    assertThat(source.pollNonblocking().leftOrNull()?.errno).isEqualTo(AGAIN)
                    output.write(it)
                    assertThat(source.pollNonblocking()).isEqualTo(StdioPollEvent(bytesAvailable = 1).right())
                    assertThat(source.readAtMostTo(Buffer(), 1)).isEqualTo(1L)
                }
            }
        }
    }

    @Test
    fun polling_after_a_read_reaches_eof_should_report_zero_bytes_without_hangup() {
        InputStreamSourceProvider { byteArrayOf().inputStream() }.open().use { source ->
            // Only a read can confirm EOF when available() returns zero.
            assertThat(source.pollNonblocking().leftOrNull()?.errno).isEqualTo(AGAIN)
            val count = (source as ByteArrayStdioSource).readToByteArray(ByteArray(1), 0, 1)
            assertThat(count).isEqualTo(-1)
            assertThat(source.pollNonblocking()).isEqualTo(StdioPollEvent().right())
        }
    }

    @Test
    fun failed_availability_check_should_report_io_error_without_hangup() {
        val input = object : InputStream() {
            override fun available(): Int = throw IOException("Cannot check input")
            override fun read(): Int = fail("Polling must not read from stdin")
        }
        InputStreamSourceProvider { input }.open().use { source ->
            assertThat(source.pollNonblocking()).isEqualTo(StdioPollEvent(errno = IO).right())
        }
    }
}
