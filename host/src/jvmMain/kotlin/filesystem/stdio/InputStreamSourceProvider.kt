/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.stdio

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.NonblockingPollError
import at.released.weh.filesystem.internal.fdresource.stdio.ByteArrayStdioSource
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.stdio.StdioPollEvent.Companion.STDIO_POLL_EVENT_SUCCESS
import kotlinx.io.Buffer
import kotlinx.io.RawSource
import kotlinx.io.asSource
import java.io.IOException
import java.io.InputStream

internal class InputStreamSourceProvider(
    private val streamProvider: () -> InputStream,
) : StdioSource.Provider {
    override fun open(): StdioSource = InputStreamStdioSource(streamProvider())
}

private class InputStreamStdioSource(
    private val inputStream: InputStream,
    private val source: RawSource = inputStream.asSource(),
) : StdioSource, ByteArrayStdioSource, RawSource by source {
    @Volatile
    private var reachedEof = false

    override fun readToByteArray(sink: ByteArray, startIndex: Int, endIndex: Int): Int =
        inputStream.read(sink, startIndex, endIndex - startIndex).also { recordRead(it.toLong()) }

    override fun readAtMostTo(sink: Buffer, byteCount: Long): Long =
        source.readAtMostTo(sink, byteCount).also(::recordRead)

    private fun recordRead(count: Long) {
        if (count != 0L) {
            reachedEof = count == -1L
        }
    }

    override fun pollNonblocking(): Either<NonblockingPollError, StdioPollEvent> {
        return try {
            val bytesAvailable = inputStream.available()
            when {
                bytesAvailable > 0 -> StdioPollEvent(bytesAvailable = bytesAvailable.toLong()).right()
                // A read at EOF completes immediately. InputStream cannot tell whether a peer disconnected.
                reachedEof -> STDIO_POLL_EVENT_SUCCESS.right()
                // A zero estimate alone does not establish EOF.
                else -> AGAIN_ERROR
            }
        } catch (_: IOException) {
            StdioPollEvent(errno = IO).right()
        }
    }

    private companion object {
        private val AGAIN_ERROR = Again("No data available").left()
    }
}
