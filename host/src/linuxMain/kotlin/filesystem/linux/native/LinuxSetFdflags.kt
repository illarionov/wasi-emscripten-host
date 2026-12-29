/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.SetFdFlagsError
import at.released.weh.filesystem.linux.fdresource.LinuxFileFdResource.NativeFileChannel
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FdflagsType
import at.released.weh.filesystem.posix.op.open.fdFdFlagsToPosixMask
import at.released.weh.filesystem.posix.op.open.fsFdFlagsMaskToPosixMask
import kotlinx.cinterop.toKStringFromUtf8
import platform.posix.EBADF
import platform.posix.EPERM
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.O_DSYNC
import platform.posix.O_NONBLOCK
import platform.posix.O_RSYNC
import platform.posix.O_SYNC
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.strerror

private val knownFlags = fsFdFlagsMaskToPosixMask.fold(0) { mask, (flag, _) -> mask or flag }

internal fun linuxSetFdflags(
    channel: NativeFileChannel,
    @FdflagsType fdFlags: Fdflags,
): Either<SetFdFlagsError, Unit> = either {
    ensure(fdFlags and knownFlags.inv() == 0) { NotSupported("Unknown file descriptor flags") }
    val current = fcntl(channel.fd.fd, F_GETFL)
    ensure(current >= 0) { errno.errnoToSetFdFlagsError() }

    // F_SETFL silently ignores sync changes. Compare native bits because O_SYNC includes O_DSYNC
    // and O_RSYNC aliases O_SYNC on Linux.
    val requested = fdFdFlagsToPosixMask(fdFlags).toInt()
    ensure((current xor requested) and (O_SYNC or O_DSYNC or O_RSYNC) == 0) {
        NotSupported("Cannot change the sync mode of an open file")
    }

    // Keep unrelated status flags intact. APPEND is emulated by the write operation.
    val updated = (current and O_NONBLOCK.inv()) or (requested and O_NONBLOCK)
    if (updated != current) {
        ensure(fcntl(channel.fd.fd, F_SETFL, updated) == 0) { errno.errnoToSetFdFlagsError() }
    }
    channel.isInAppendMode = fdFlags and FD_APPEND != 0
}

private fun Int.errnoToSetFdFlagsError(): SetFdFlagsError = when (this) {
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EPERM -> PermissionDenied("Cannot change file status flags")
    else -> InvalidArgument("Other error: $this `${strerror(this)?.toKStringFromUtf8()}`")
}
