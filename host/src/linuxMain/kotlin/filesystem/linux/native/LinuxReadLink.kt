/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.left
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.ReadLinkError
import at.released.weh.filesystem.error.ResolveRelativePathErrors
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.host.platform.linux.readlinkat
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.io.bytestring.ByteString
import platform.posix.EACCES
import platform.posix.EBADF
import platform.posix.EINVAL
import platform.posix.EIO
import platform.posix.ELOOP
import platform.posix.ENAMETOOLONG
import platform.posix.ENOENT
import platform.posix.ENOMEM
import platform.posix.ENOTDIR
import platform.posix.PATH_MAX
import platform.posix.errno

private const val PATH_STEP = 1024
private val MAX_PATH_SIZE = maxOf(1024 * 1024, PATH_MAX)

internal fun linuxReadLink(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
): Either<ReadLinkError, PosixRealPath> = readLinkAt(baseDirectoryFd.linuxFd, path.kString)

internal fun linuxReadLink(fd: LinuxPathFd): Either<ReadLinkError, PosixRealPath> = readLinkAt(fd.raw, "")

@Suppress("ReturnCount")
private fun readLinkAt(
    fd: Int,
    path: String,
): Either<ReadLinkError, PosixRealPath> {
    var bufSize = PATH_MAX

    do {
        val buf = ByteArray(bufSize)
        val bytesWritten = buf.usePinned {
            readlinkat(
                fd,
                path,
                it.addressOf(0),
                bufSize.toULong(),
            )
        }
        when {
            bytesWritten < 0 -> return errno.errnoToReadLinkError(path).left()
            bytesWritten < bufSize -> return PosixRealPath.create(ByteString(buf, 0, bytesWritten.toInt()))
                .mapLeft<ResolveRelativePathErrors>(PathError::toResolveRelativePathErrors)
            bufSize == MAX_PATH_SIZE -> return NameTooLong("Symbolic link target is too long").left()
            else -> bufSize = (bufSize + PATH_STEP).coerceAtMost(MAX_PATH_SIZE)
        }
    } while (true)
}

private fun Int.errnoToReadLinkError(path: String): ReadLinkError = when (this) {
    EACCES -> AccessDenied("Access denied")
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EINVAL -> InvalidArgument("Invalid argument in request")
    EIO -> IoError("I/o error on readlink")
    ELOOP -> TooManySymbolicLinks("Too many symlinks while resolving request")
    ENAMETOOLONG -> NameTooLong("Name too long while resolving request")
    // With an empty pathname, ENOENT means the opened object is not a symbolic link.
    ENOENT -> if (path.isEmpty()) InvalidArgument("Not a symbolic link") else NoEntry("No such file")
    ENOMEM -> IoError("No memory")
    ENOTDIR -> NotDirectory("Error while resolving request path: not a directory")
    else -> InvalidArgument("Error `$this`")
}
