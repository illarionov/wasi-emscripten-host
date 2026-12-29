/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.fdresource.nio

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.FileTooBig
import java.io.IOException
import java.nio.Buffer
import java.nio.ByteBuffer

internal const val MAX_BUF_SIZE = 8192L
private const val MAX_CONSECUTIVE_ZERO_WRITES = 3

/** Fills the range from [startPosition] up to but excluding [endPosition] without moving the file position. */
internal fun NioFileChannel.extendWithZeros(
    startPosition: Long,
    endPosition: Long,
): Either<FileTooBig, Unit> {
    val appendBytes = endPosition - startPosition
    if (appendBytes <= 0) {
        return Unit.right()
    }
    if (appendBytes > maxZeroFillBytesPerOperation) {
        return FileTooBig("Zero fill exceeds the limit of $maxZeroFillBytesPerOperation bytes").left()
    }

    val buffer = ByteBuffer.allocate(appendBytes.coerceAtMost(MAX_BUF_SIZE).toInt())
    // Write the last block first so an unsupported file size fails early.
    val lastBlockSize = (appendBytes - 1) % MAX_BUF_SIZE + 1
    val lastBlockPosition = endPosition - lastBlockSize
    fillWithZeros(buffer, lastBlockPosition, endPosition)

    // NIO leaves the contents of the gap unspecified. A later failure can leave the file extended.
    fillWithZeros(buffer, startPosition, lastBlockPosition)
    return Unit.right()
}

private fun NioFileChannel.fillWithZeros(
    zeros: ByteBuffer,
    startPosition: Long,
    endPosition: Long,
) {
    var position = startPosition
    var consecutiveZeroWrites = 0
    while (position < endPosition) {
        // The covariant ByteBuffer methods from Java 9 are missing on older Android versions.
        val buffer: Buffer = zeros
        buffer.position(0)
        buffer.limit((endPosition - position).coerceAtMost(MAX_BUF_SIZE).toInt())
        val written = channel.write(zeros, position)
        if (written == 0) {
            consecutiveZeroWrites++
            if (consecutiveZeroWrites >= MAX_CONSECUTIVE_ZERO_WRITES) {
                throw IOException("No progress while filling the file with zeros")
            }
        } else {
            consecutiveZeroWrites = 0
            position += written
        }
    }
}
