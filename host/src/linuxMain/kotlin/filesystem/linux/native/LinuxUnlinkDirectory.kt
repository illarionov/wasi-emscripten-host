/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.UnlinkError
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.nativefunc.errnoToUnlinkError
import at.released.weh.host.platform.linux.AT_REMOVEDIR
import at.released.weh.host.platform.linux.unlinkat
import platform.posix.errno

internal fun linuxUnlinkDirectory(
    directoryFd: NativeDirectoryFd,
    path: PosixRealPath,
): Either<UnlinkError, Unit> {
    val resultCode = unlinkat(directoryFd.linuxFd, path.kString, AT_REMOVEDIR)
    return if (resultCode == 0) {
        Unit.right()
    } else {
        errno.errnoToUnlinkError().left()
    }
}
