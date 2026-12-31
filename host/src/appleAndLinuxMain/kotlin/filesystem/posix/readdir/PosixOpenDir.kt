/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.readdir

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.Mfile
import at.released.weh.filesystem.error.Nfile
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.ReadDirError
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_CLOEXEC
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_DIRECTORY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.nativefunc.PosixOpenCommand
import at.released.weh.filesystem.posix.nativefunc.posixClose
import kotlinx.cinterop.CPointer
import platform.posix.DIR
import platform.posix.EACCES
import platform.posix.EBADF
import platform.posix.EMFILE
import platform.posix.ENFILE
import platform.posix.ENOENT
import platform.posix.ENOMEM
import platform.posix.ENOTDIR
import platform.posix.errno
import platform.posix.fdopendir
import platform.posix.strerror

private val CURRENT_DIRECTORY = PosixRealPath.create(".").getOrElse { error("Invalid directory path") }

/**
 * Opens an independent stream for the directory referenced by [fd].
 *
 * We reopen `.` relative to [fd] so each listing starts at the beginning with its own offset.
 * We avoid `dup()` because the duplicate would share the offset with [fd], and `fdopendir()`
 * preserves that offset. Calling `rewinddir()` would reset the position for all such streams.
 * Reading one stream to the end could then make another miss entries when its buffer runs out.
 */
internal fun posixOpenDirectoryStream(
    fd: NativeDirectoryFd,
    posixOpen: PosixOpenCommand,
): Either<ReadDirError, CPointer<DIR>> {
    return posixOpen(fd, CURRENT_DIRECTORY, O_RDONLY or O_DIRECTORY or O_CLOEXEC, 0, null)
        .mapLeft { if (it is ReadDirError) it else IoError(it.message) }
        .flatMap { posixOpenDir(NativeDirectoryFd(it)) }
}

/**
 * Takes ownership of [fd] and opens a directory stream.
 * On success, `closedir` releases [fd]. On failure, this function closes it immediately.
 */
internal fun posixOpenDir(
    fd: NativeDirectoryFd,
): Either<ReadDirError, CPointer<DIR>> {
    val dir = fdopendir(fd.raw) ?: run {
        val error = errno
        posixClose(fd)
        return error.errnoToReadDirError().left()
    }
    return dir.right()
}

private fun Int.errnoToReadDirError(): ReadDirError = when (this) {
    EACCES -> AccessDenied("Access denied")
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EMFILE -> Mfile("Too many open files")
    ENFILE -> Nfile("Too many open files")
    ENOENT -> NoEntry("Directory does not exist")
    ENOMEM -> IoError("No memory")
    ENOTDIR -> NotDirectory("Not a directory")
    else -> IoError("Error $this (${strerror(this)})")
}
