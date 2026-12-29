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
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.UnlinkError
import at.released.weh.filesystem.model.Filetype.DIRECTORY
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.nativefunc.errnoToUnlinkError
import platform.posix.errno
import platform.posix.unlinkat

internal fun appleUnlinkFile(
    directoryFd: NativeDirectoryFd,
    path: PosixRealPath,
): Either<UnlinkError, Unit> {
    val resultCode = unlinkat(
        directoryFd.posixFd,
        path.kString,
        0,
    )
    return if (resultCode == 0) {
        Unit.right()
    } else {
        val originalError = errno.errnoToUnlinkError()
        if (originalError is PermissionDenied) {
            val isDirectory = appleStat(directoryFd, path, false)
                .fold(
                    ifLeft = { false },
                    ifRight = { it.type == DIRECTORY },
                )
            if (isDirectory) {
                PathIsDirectory("Path is directory").left()
            } else {
                originalError.left()
            }
        } else {
            originalError.left()
        }
    }
}
