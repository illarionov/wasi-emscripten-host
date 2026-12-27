/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.CheckAccessError
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.op.checkaccess.FileAccessibilityCheck
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.nativefunc.CheckAccessMapper.checkAccessErrnoToCheckAccessError
import at.released.weh.filesystem.posix.nativefunc.CheckAccessMapper.fileAccessibilityCheckToPosixModeFlags
import at.released.weh.host.platform.linux.AT_EACCESS
import at.released.weh.host.platform.linux.AT_EMPTY_PATH
import at.released.weh.host.platform.linux.SYS_faccessat2
import kotlinx.cinterop.cstr
import platform.posix.errno
import platform.posix.syscall

/**
 * Checks [mode] for [path] relative to [baseDirectoryFd]. Follows the final symbolic
 * link only when [followSymlinks] is true. Uses effective user and group IDs for
 * lookup and access checks if [useEffectiveUserId] is true, or real IDs otherwise.
 */
internal fun linuxCheckAccess(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    mode: Set<FileAccessibilityCheck>,
    useEffectiveUserId: Boolean,
    followSymlinks: Boolean,
): Either<CheckAccessError, Unit> =
    checkAccessAt(baseDirectoryFd.linuxFd, path.kString, mode, useEffectiveUserId, linuxAtFlags(followSymlinks))

/**
 * Checks [mode] on the already resolved object without following symbolic links.
 * Uses effective IDs if [useEffectiveUserId] is true, or real IDs otherwise.
 */
internal fun linuxCheckAccess(
    fd: LinuxPathFd,
    mode: Set<FileAccessibilityCheck>,
    useEffectiveUserId: Boolean,
): Either<CheckAccessError, Unit> = checkAccessAt(fd.raw, "", mode, useEffectiveUserId, AT_EMPTY_PATH)

private fun checkAccessAt(
    fd: Int,
    path: String,
    mode: Set<FileAccessibilityCheck>,
    useEffectiveUserId: Boolean,
    atFlags: Int,
): Either<CheckAccessError, Unit> {
    val flags = atFlags or (if (useEffectiveUserId) AT_EACCESS else 0)
    val resultCode = syscall(
        SYS_faccessat2.toLong(),
        fd,
        path.cstr,
        fileAccessibilityCheckToPosixModeFlags(mode),
        flags,
    )
    return if (resultCode == 0L) {
        Unit.right()
    } else {
        checkAccessErrnoToCheckAccessError(errno).left()
    }
}
