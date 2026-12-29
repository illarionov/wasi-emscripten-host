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
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.RenameError
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.nativefunc.errnoToRenameError
import platform.posix.EDEADLK
import platform.posix.ENOTSUP
import platform.posix.errno
import platform.posix.renameat

internal fun appleRename(
    oldPathFd: NativeDirectoryFd,
    oldPath: PosixRealPath,
    newPathFd: NativeDirectoryFd,
    newPath: PosixRealPath,
): Either<RenameError, Unit> {
    val resultCode = renameat(
        oldPathFd.posixFd,
        oldPath.kString,
        newPathFd.posixFd,
        newPath.kString,
    )
    return if (resultCode == 0) {
        Unit.right()
    } else {
        errno.errnoToAppleRenameError().left()
    }
}

private fun Int.errnoToAppleRenameError(): RenameError = when (this) {
    EDEADLK -> IoError("Cannot materialize dataless file")
    ENOTSUP -> InvalidArgument("Invalid flags")
    else -> errnoToRenameError()
}
