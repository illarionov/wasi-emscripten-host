/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.fdresource.nio

import arrow.core.Either
import arrow.core.flatten
import arrow.core.right
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.TruncateError
import java.io.IOException
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonWritableChannelException

internal fun NioFileChannel.truncate(length: Long): Either<TruncateError, Unit> = Either.catch {
    val size = channel.size()
    if (length < size) {
        val filePosition = channel.position()
        channel.truncate(length)
        // FileChannel.truncate moves a cursor past the new end back to EOF.
        if (filePosition > length) {
            channel.position(filePosition)
        }
        Unit.right()
    } else {
        extendWithZeros(size, length)
    }
}.mapLeft { error ->
    toTruncateError(error)
}.flatten()

private fun NioFileChannel.toTruncateError(error: Throwable): TruncateError =
    when (error) {
        is NonWritableChannelException -> BadFileDescriptor("Read-only channel")
        is ClosedChannelException -> BadFileDescriptor("File `$path` is not open")
        is IllegalArgumentException -> InvalidArgument("Negative length")
        is IOException -> IoError("I/O Error: ${error.message}")
        else -> throw IllegalStateException("Unexpected error", error)
    }
