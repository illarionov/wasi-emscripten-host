/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.ReadOnlyFileSystem
import at.released.weh.filesystem.error.SetTimestampError
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.host.platform.linux.AT_EMPTY_PATH
import at.released.weh.host.platform.linux.UTIME_OMIT
import at.released.weh.host.platform.linux.utimensat
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import platform.posix.EACCES
import platform.posix.EBADF
import platform.posix.EINVAL
import platform.posix.EIO
import platform.posix.ELOOP
import platform.posix.ENAMETOOLONG
import platform.posix.ENOENT
import platform.posix.ENOTDIR
import platform.posix.EPERM
import platform.posix.EROFS
import platform.posix.ESRCH
import platform.posix.errno
import platform.posix.futimens
import platform.posix.timespec

internal fun linuxSetTimestamp(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    atimeNanoseconds: Long?,
    mtimeNanoseconds: Long?,
    followSymlinks: Boolean,
): Either<SetTimestampError, Unit> {
    // With two UTIME_OMIT values, utimensat skips lookup even for a missing path.
    if (atimeNanoseconds == null && mtimeNanoseconds == null) {
        return platformFstatat(baseDirectoryFd, path, followSymlinks).mapLeft(Int::errnoToSetTimestampError).map { }
    }
    return setTimes(atimeNanoseconds, mtimeNanoseconds) { times ->
        utimensat(baseDirectoryFd.linuxFd, path.kString, times, linuxAtFlags(followSymlinks))
    }
}

internal fun linuxSetTimestamp(
    fd: LinuxPathFd,
    atimeNanoseconds: Long?,
    mtimeNanoseconds: Long?,
): Either<SetTimestampError, Unit> {
    if (atimeNanoseconds == null && mtimeNanoseconds == null) {
        return Unit.right()
    }
    return setTimes(atimeNanoseconds, mtimeNanoseconds) { times ->
        utimensat(fd.raw, "", times, AT_EMPTY_PATH)
    }
}

internal fun linuxSetTimestamp(
    fd: NativeDirectoryFd,
    atimeNanoseconds: Long?,
    mtimeNanoseconds: Long?,
): Either<SetTimestampError, Unit> {
    require(fd != NativeDirectoryFd.CURRENT_WORKING_DIRECTORY)
    return setTimes(atimeNanoseconds, mtimeNanoseconds) { times -> futimens(fd.raw, times) }
}

internal fun linuxSetTimestamp(
    fd: NativeFileFd,
    atimeNanoseconds: Long?,
    mtimeNanoseconds: Long?,
): Either<SetTimestampError, Unit> =
    setTimes(atimeNanoseconds, mtimeNanoseconds) { times -> futimens(fd.fd, times) }

private inline fun setTimes(
    atimeNanoseconds: Long?,
    mtimeNanoseconds: Long?,
    update: (CPointer<timespec>) -> Int,
): Either<SetTimestampError, Unit> = memScoped {
    val times: CPointer<timespec> = allocArray(2)
    times[0].set(atimeNanoseconds)
    times[1].set(mtimeNanoseconds)

    if (update(times) == 0) {
        Unit.right()
    } else {
        errno.errnoToSetTimestampError().left()
    }
}

@Suppress("MagicNumber")
internal fun timespec.set(timeNanoseconds: Long?) {
    if (timeNanoseconds != null) {
        tv_sec = timeNanoseconds / 1_000_000_000L
        tv_nsec = timeNanoseconds % 1_000_000_000L
    } else {
        tv_sec = 0
        tv_nsec = UTIME_OMIT
    }
}

private fun Int.errnoToSetTimestampError(): SetTimestampError = when (this) {
    EACCES -> AccessDenied("Access denied")
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EINVAL -> InvalidArgument("Invalid argument")
    EIO -> IoError("I/O error setting timestamps")
    ELOOP -> TooManySymbolicLinks("Too many symlinks while resolving")
    ENAMETOOLONG -> NameTooLong("Name too long while resolving")
    ENOENT -> NoEntry("Component of request path does not exist")
    ENOTDIR -> NotDirectory("Error while resolving request path: not a directory")
    EPERM -> PermissionDenied("Permission denied")
    EROFS -> ReadOnlyFileSystem("Read-only file system")
    ESRCH -> PermissionDenied("Search permission denied")
    else -> InvalidArgument("Error `$this`")
}
