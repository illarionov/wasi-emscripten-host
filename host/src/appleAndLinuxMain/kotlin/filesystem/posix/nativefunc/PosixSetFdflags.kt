/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.SetFdFlagsError
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FdflagsType
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.op.open.fdFdFlagsToPosixMask
import at.released.weh.filesystem.posix.op.open.fsFdFlagsMaskToPosixMask
import kotlinx.cinterop.toKStringFromUtf8
import platform.posix.EBADF
import platform.posix.EPERM
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.O_APPEND
import platform.posix.O_DSYNC
import platform.posix.O_NONBLOCK
import platform.posix.O_SYNC
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.strerror

private val knownFlags = fsFdFlagsMaskToPosixMask.fold(0) { mask, (flag, _) -> mask or flag }

internal fun posixSetFdflags(
    fd: NativeFileFd,
    @FdflagsType fdFlags: Fdflags,
    useNativeAppend: Boolean,
): Either<SetFdFlagsError, Unit> = either {
    ensure(fdFlags and knownFlags.inv() == 0) { NotSupported("Unknown file descriptor flags") }
    val current = fcntl(fd.fd, F_GETFL)
    ensure(current >= 0) { errno.errnoToSetFdFlagsError() }

    // F_SETFL can silently ignore sync changes. Both platforms map FD_RSYNC to O_SYNC,
    // and on Linux O_SYNC also includes O_DSYNC.
    val requested = fdFdFlagsToPosixMask(fdFlags).toInt()
    ensure((current xor requested) and (O_SYNC or O_DSYNC) == 0) {
        NotSupported("Cannot change the sync mode of an open file")
    }

    val mutableFlags = if (useNativeAppend) O_NONBLOCK or O_APPEND else O_NONBLOCK
    val updated = (current and mutableFlags.inv()) or (requested and mutableFlags)
    if (updated != current) {
        ensure(fcntl(fd.fd, F_SETFL, updated) == 0) { errno.errnoToSetFdFlagsError() }
    }
}

private fun Int.errnoToSetFdFlagsError(): SetFdFlagsError = when (this) {
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EPERM -> PermissionDenied("Cannot change file status flags")
    else -> InvalidArgument("Other error: $this `${strerror(this)?.toKStringFromUtf8()}`")
}
