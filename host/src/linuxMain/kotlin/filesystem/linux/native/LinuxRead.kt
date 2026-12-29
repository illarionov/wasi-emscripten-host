/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import at.released.weh.filesystem.error.ReadError
import at.released.weh.filesystem.linux.fdresource.LinuxFileFdResource.NativeFileChannel
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.Position
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.nativefunc.callReadWrite
import at.released.weh.filesystem.posix.nativefunc.errnoToReadError
import kotlinx.cinterop.CPointer
import platform.posix.iovec
import platform.posix.preadv
import platform.posix.readv

internal fun linuxRead(
    nativeChannel: NativeFileChannel,
    iovecs: List<FileSystemByteBuffer>,
    strategy: ReadWriteStrategy,
): Either<ReadError, ULong> = linuxRead(nativeChannel.fd, iovecs, strategy)

private fun linuxRead(
    nativeFd: NativeFileFd,
    iovecs: List<FileSystemByteBuffer>,
    strategy: ReadWriteStrategy,
): Either<ReadError, ULong> = when (strategy) {
    CurrentPosition -> linuxReadChangePosition(nativeFd, iovecs)
    is Position -> linuxReadDoNotChangePosition(nativeFd, strategy.position, iovecs)
}

private fun linuxReadChangePosition(
    nativeFd: NativeFileFd,
    iovecs: List<FileSystemByteBuffer>,
): Either<ReadError, ULong> {
    return callReadWrite(nativeFd, iovecs) { fd, iovecsPointer: CPointer<iovec>, size ->
        readv(fd.fd, iovecsPointer, size)
    }.mapLeft { errNo -> errNo.errnoToReadError(nativeFd, iovecs) }
}

private fun linuxReadDoNotChangePosition(
    nativeFd: NativeFileFd,
    offset: Long,
    iovecs: List<FileSystemByteBuffer>,
): Either<ReadError, ULong> {
    return callReadWrite(nativeFd, iovecs) { fd, iovecsPointer, size ->
        preadv(fd.fd, iovecsPointer, size, offset)
    }.mapLeft { errNo -> errNo.errnoToReadError(nativeFd, iovecs) }
}
