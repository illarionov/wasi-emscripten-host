/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.fdresource.nio

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.Interrupted
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.ext.asByteBuffer
import at.released.weh.filesystem.model.Whence.END
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.Position
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.AsynchronousCloseException
import java.nio.channels.ClosedByInterruptException
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonWritableChannelException

internal fun NioFileChannel.nioWrite(
    cIovecs: List<FileSystemByteBuffer>,
    strategy: ReadWriteStrategy,
) = if (cIovecs.size == 1) {
    nioWrite(cIovecs[0].asByteBuffer(), strategy)
} else {
    nioWrite(Array(cIovecs.size) { cIovecs[it].asByteBuffer() }, strategy)
}

@InternalWasiEmscriptenHostApi
public fun NioFileChannel.nioWrite(
    buffer: ByteBuffer,
    strategy: ReadWriteStrategy,
): Either<WriteError, ULong> = when (strategy) {
    CurrentPosition -> writeChangePosition { channel.write(buffer).toULong() }
    is Position -> writeCatching { channel.write(buffer, strategy.position).toULong() }
}

@InternalWasiEmscriptenHostApi
public fun NioFileChannel.nioWrite(
    cIovecs: Array<ByteBuffer>,
    strategy: ReadWriteStrategy,
): Either<WriteError, ULong> = when (strategy) {
    CurrentPosition -> writeChangePosition { channel.write(cIovecs).toULong() }
    is Position -> writeDoNotChangePosition(strategy.position, cIovecs)
}

private fun NioFileChannel.writeDoNotChangePosition(
    startPosition: Long,
    cIovecs: Array<ByteBuffer>,
): Either<WriteError, ULong> = either {
    var position = startPosition

    var totalBytesWritten = 0UL
    for (byteBuffer in cIovecs) {
        val bytesWritten = writeCatching {
            channel.write(byteBuffer, position)
        }.bind()
        if (bytesWritten > 0) {
            position += bytesWritten
            totalBytesWritten += bytesWritten.toULong()
        }
        if (byteBuffer.hasRemaining()) {
            break
        }
    }
    totalBytesWritten
}

private inline fun NioFileChannel.writeChangePosition(
    write: () -> ULong,
): Either<WriteError, ULong> = either {
    if (!isInAppendMode()) {
        return writeCatching(write)
    }

    // NIO emulates append with a separate seek so positional writes can still use explicit offsets.
    val originalPosition = getPosition().mapLeft(::toWriteError).bind()
    val end = resolveWhencePosition(0, END).mapLeft(::toWriteError).bind()
    if (originalPosition == end) {
        return writeCatching(write)
    }

    setPosition(end).mapLeft(::toWriteError).bind()
    writeCatching(write)
        .onLeft {
            // Keep the write error even if the channel closed before the position could be restored.
            setPosition(originalPosition)
        }.bind()
}

@InternalWasiEmscriptenHostApi
public inline fun <R : Any> writeCatching(
    block: () -> R,
): Either<WriteError, R> = Either.catch {
    block()
}.mapLeft {
    when (it) {
        is ClosedByInterruptException -> IoError("Interrupted")
        is AsynchronousCloseException -> IoError("Channel closed on other thread")
        is ClosedChannelException -> Interrupted("Channel closed")
        is NonWritableChannelException -> BadFileDescriptor("Non writeable channel")
        is IOException -> IoError("I/O error: ${it.message}")
        else -> throw IllegalStateException("Unexpected error", it)
    }
}

private fun toWriteError(error: ChannelPositionError): WriteError = when (error) {
    is ChannelPositionError.ClosedChannel -> IoError(error.message)
    is ChannelPositionError.IoError -> IoError(error.message)
    is ChannelPositionError.InvalidArgument, is ChannelPositionError.Overflow -> InvalidArgument(error.message)
}
