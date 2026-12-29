/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.apple.nativefunc

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.apple.ext.posixFd
import at.released.weh.filesystem.error.HardlinkError
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.nativefunc.errnoToHardlinkError
import platform.posix.AT_SYMLINK_FOLLOW
import platform.posix.EDEADLK
import platform.posix.ENOTSUP
import platform.posix.errno
import platform.posix.linkat

internal fun appleHardlink(
    oldBaseDirectoryFd: NativeDirectoryFd,
    oldPath: PosixRealPath,
    newBaseDirectoryFd: NativeDirectoryFd,
    newPath: PosixRealPath,
    followSymlinks: Boolean = false,
): Either<HardlinkError, Unit> {
    var flags = 0
    if (followSymlinks) {
        flags = flags or AT_SYMLINK_FOLLOW
    }

    val resultCode = linkat(
        oldBaseDirectoryFd.posixFd,
        oldPath.kString,
        newBaseDirectoryFd.posixFd,
        newPath.kString,
        flags,
    )
    return if (resultCode == 0) {
        Unit.right()
    } else {
        errno.errnoToAppleHardlinkError().left()
    }
}

private fun Int.errnoToAppleHardlinkError(): HardlinkError = when (this) {
    EDEADLK -> IoError("Cannot materialize dataless file")
    ENOTSUP -> NotSupported("Not supported by filesystem")
    else -> errnoToHardlinkError()
}
