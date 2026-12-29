/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.nativefunc

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.FallocateError
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.Nfile
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.StatError
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.op.fallocate.fallocateEndPosition
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.windows.nativefunc.readwrite.writeDoNotChangePosition
import at.released.weh.filesystem.windows.win32api.fileinfo.getFileStandardInfo
import at.released.weh.filesystem.windows.win32api.fileinfo.setFileAllocationSize
import platform.windows.HANDLE

internal fun HANDLE.fallocate(offset: Long, length: Long): Either<FallocateError, Unit> = either {
    val newFileSize = fallocateEndPosition(offset, length).bind()

    val standardInfo = getFileStandardInfo().mapLeft(StatError::toFallocateError).bind()

    val fileSize = standardInfo.endOfFile

    if (newFileSize > fileSize) {
        if (newFileSize > standardInfo.allocationSize) {
            setFileAllocationSize(newFileSize).bind()
        }
        // Reserving space does not extend the file. Write the last byte to set the new size
        // without changing the current file position.
        val written = writeDoNotChangePosition(
            (newFileSize - 1).toULong(),
            listOf(FileSystemByteBuffer(ByteArray(1))),
        ).mapLeft(WriteError::toFallocateError).bind()
        if (written == 0UL) {
            raise(IoError("Could not write the last byte of the file"))
        }
    }
}

private fun WriteError.toFallocateError(): FallocateError = when (this) {
    is FallocateError -> this
    is NotCapable -> BadFileDescriptor(message)
    else -> IoError(message)
}

private fun StatError.toFallocateError(): FallocateError = when (this) {
    is AccessDenied -> IoError(this.message)
    is Again -> IoError(message)
    is BadFileDescriptor -> this
    is InvalidArgument -> this
    is IoError -> this
    is NameTooLong -> InvalidArgument(this.message)
    is NoEntry -> InvalidArgument(this.message)
    is NotCapable -> InvalidArgument(this.message)
    is NotDirectory -> InvalidArgument(this.message)
    is TooManySymbolicLinks -> InvalidArgument(this.message)
    is Nfile -> IoError(message)
}
