/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.fdresource.nio

import arrow.core.Either
import arrow.core.flatten
import arrow.core.getOrElse
import arrow.core.left
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.FallocateError
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.op.fallocate.fallocateEndPosition
import java.io.IOException
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonWritableChannelException

internal fun NioFileChannel.nioFallocate(
    offset: Long,
    length: Long,
): Either<FallocateError, Unit> {
    val endPosition = fallocateEndPosition(offset, length).getOrElse { return it.left() }
    return Either.catch {
        extendWithZeros(maxOf(offset, channel.size()), endPosition)
    }.mapLeft(::fallocateThrowableToFallocateError).flatten()
}

private fun fallocateThrowableToFallocateError(error: Throwable): FallocateError = when (error) {
    is NonWritableChannelException -> BadFileDescriptor("Read-only channel")
    is ClosedChannelException -> BadFileDescriptor("File is not open")
    is IllegalArgumentException -> InvalidArgument("Negative length")
    is IOException -> IoError("I/O Error: ${error.message}")
    else -> throw IllegalStateException("Unexpected error", error)
}
