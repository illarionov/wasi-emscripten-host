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
import at.released.weh.filesystem.error.ChmodError
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.ReadOnlyFileSystem
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.model.FileMode
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.host.platform.linux.AT_EMPTY_PATH
import at.released.weh.host.platform.linux.AT_SYMLINK_NOFOLLOW
import at.released.weh.host.platform.linux.SYS_fchmodat2
import at.released.weh.host.platform.linux.fchmodat
import kotlinx.cinterop.cstr
import platform.posix.EACCES
import platform.posix.EBADF
import platform.posix.EINVAL
import platform.posix.EIO
import platform.posix.ELOOP
import platform.posix.ENAMETOOLONG
import platform.posix.ENOENT
import platform.posix.ENOMEM
import platform.posix.ENOSYS
import platform.posix.ENOTDIR
import platform.posix.ENOTSUP
import platform.posix.EPERM
import platform.posix.EROFS
import platform.posix.errno
import platform.posix.fchmod
import platform.posix.syscall

internal fun linuxChmod(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    @FileMode mode: Int,
    followSymlinks: Boolean,
): Either<ChmodError, Unit> = if (followSymlinks) {
    fchmodat(baseDirectoryFd.linuxFd, path.kString, mode.toUInt(), 0).toChmodResult()
} else {
    chmodAt2(baseDirectoryFd.linuxFd, path.kString, mode, AT_SYMLINK_NOFOLLOW)
}

internal fun linuxChmod(fd: LinuxPathFd, @FileMode mode: Int): Either<ChmodError, Unit> =
    chmodAt2(fd.raw, "", mode, AT_EMPTY_PATH)

private fun chmodAt2(fd: Int, path: String, @FileMode mode: Int, flags: Int): Either<ChmodError, Unit> {
    val result = syscall(SYS_fchmodat2.toLong(), fd, path.cstr, mode.toUInt(), flags)
    if (result == 0L) {
        return Unit.right()
    }
    // Older kernels lack fchmodat2 or reject AT_EMPTY_PATH.
    return when (val error = errno) {
        ENOSYS, EINVAL -> NotSupported("Kernel does not support the requested fchmodat2 flags").left()
        else -> error.errnoToChmodError().left()
    }
}

internal fun linuxChmodFd(fd: NativeDirectoryFd, @FileMode mode: Int): Either<ChmodError, Unit> {
    require(fd != NativeDirectoryFd.CURRENT_WORKING_DIRECTORY)
    return fchmod(fd.raw, mode.toUInt()).toChmodResult()
}

internal fun linuxChmodFd(fd: NativeFileFd, @FileMode mode: Int): Either<ChmodError, Unit> =
    fchmod(fd.fd, mode.toUInt()).toChmodResult()

private fun Int.toChmodResult(): Either<ChmodError, Unit> =
    if (this == 0) Unit.right() else errno.errnoToChmodError().left()

private fun Int.errnoToChmodError(): ChmodError = when (this) {
    EACCES -> AccessDenied("Access denied")
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EINVAL -> InvalidArgument("Invalid argument in request")
    EIO -> IoError("I/O error")
    ELOOP -> TooManySymbolicLinks("Too many symlinks while resolving request")
    ENAMETOOLONG -> NameTooLong("Name too long while resolving request")
    ENOENT -> NoEntry("Component of request path does not exist")
    ENOMEM -> IoError("No memory")
    ENOTDIR -> NotDirectory("Error while resolving request path: not a directory")
    ENOTSUP -> NotSupported("Flag not supported.")
    EPERM -> AccessDenied("file is immutable or append-only.")
    EROFS -> ReadOnlyFileSystem(
        "Write permission requested for a file on a read-only filesystem.",
    )

    else -> InvalidArgument("Error `$this`")
}
