/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.FdAttributesError
import at.released.weh.filesystem.error.Interrupted
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.fdrights.FdRightsBlock
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.linux.fdresource.LinuxFileFdResource.NativeFileChannel
import at.released.weh.filesystem.model.FdFlag
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.fdattributes.FdAttributesResult
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.ext.toFdAttributesError
import at.released.weh.filesystem.posix.op.open.posixMaskToFsFdFlags
import platform.posix.EBADF
import platform.posix.EINTR
import platform.posix.F_GETFL
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.strerror

internal fun linuxFdAttributes(
    channel: NativeFileChannel,
): Either<FdAttributesError, FdAttributesResult> = either {
    val flags = readRawFileStatus(channel.fd.fd).bind()
    val type = channel.cachedType ?: linuxFstatType(channel.fd.fd) { raise(it.toFdAttributesError()) }
        .also { channel.cachedType = it }
    channel.rights.toFdAttributes(type, if (channel.isInAppendMode) flags or FdFlag.FD_APPEND else flags)
}

internal fun linuxFdAttributes(
    fd: NativeDirectoryFd,
    rights: FdRightsBlock,
): Either<FdAttributesError, FdAttributesResult> = readRawFileStatus(fd.linuxFd).map { flags ->
    rights.toFdAttributes(Filetype.DIRECTORY, flags)
}

private fun FdRightsBlock.toFdAttributes(type: Filetype, flags: Fdflags) = FdAttributesResult(
    type = type,
    flags = flags,
    rights = rights,
    inheritingRights = rightsInheriting,
)

private fun readRawFileStatus(
    fd: Int,
): Either<FdAttributesError, Fdflags> {
    val exitCode = fcntl(fd, F_GETFL)
    return if (exitCode >= 0) {
        posixMaskToFsFdFlags(exitCode).right()
    } else {
        errno.getflErrnoToFdAttributesError().left()
    }
}

private fun Int.getflErrnoToFdAttributesError(): FdAttributesError = when (this) {
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EINTR -> Interrupted("Interrupted by signal")
    else -> InvalidArgument("Can not get file status. Errno: $this `${strerror(this)}`")
}
