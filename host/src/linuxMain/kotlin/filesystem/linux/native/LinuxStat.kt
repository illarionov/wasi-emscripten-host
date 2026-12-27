/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.StatError
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.ext.posixModeTypeToFiletype
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.EACCES
import platform.posix.EBADF
import platform.posix.EINVAL
import platform.posix.ELOOP
import platform.posix.ENAMETOOLONG
import platform.posix.ENOENT
import platform.posix.ENOMEM
import platform.posix.ENOTDIR
import platform.posix.errno
import platform.posix.fstat
import platform.posix.stat

internal expect fun platformFstatat(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    followSymlinks: Boolean,
): Either<Int, StructStat>

internal expect fun platformFstatFd(fd: Int): Either<Int, StructStat>

internal fun linuxStat(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    followSymlinks: Boolean,
): Either<StatError, StructStat> =
    platformFstatat(baseDirectoryFd, path, followSymlinks).mapLeft(Int::errnoToStatError)

internal fun linuxStatFd(fd: NativeDirectoryFd): Either<StatError, StructStat> {
    require(fd != NativeDirectoryFd.CURRENT_WORKING_DIRECTORY)
    return linuxFstat(fd.raw)
}

internal fun linuxStatFd(fd: NativeFileFd): Either<StatError, StructStat> = linuxFstat(fd.fd)

internal fun linuxStatFd(fd: LinuxPathFd): Either<StatError, StructStat> = linuxFstat(fd.raw)

/** Reads only the file type, avoiding conversion of the full stat buffer to [StructStat]. */
internal inline fun linuxFstatType(fd: Int, onError: (StatError) -> Nothing): Filetype = memScoped {
    val buf = alloc<stat>()
    if (fstat(fd, buf.ptr) != 0) {
        onError(errno.errnoToStatError())
    }
    posixModeTypeToFiletype(buf.st_mode)
}

private fun linuxFstat(fd: Int): Either<StatError, StructStat> =
    platformFstatFd(fd).mapLeft(Int::errnoToStatError)

private fun Int.errnoToStatError(): StatError = when (this) {
    EACCES -> AccessDenied("Access denied")
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EINVAL -> InvalidArgument("Invalid argument")
    ELOOP -> TooManySymbolicLinks("Too many symlinks while resolving request")
    ENAMETOOLONG -> NameTooLong("Name too long while resolving request")
    ENOENT -> NoEntry("Component of request path does not exist")
    ENOMEM -> IoError("No memory")
    ENOTDIR -> NotDirectory("Not a directory")
    else -> InvalidArgument("Error `$this`")
}
