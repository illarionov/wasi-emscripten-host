/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.HardlinkError
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.nativefunc.errnoToHardlinkError
import at.released.weh.host.platform.linux.AT_SYMLINK_FOLLOW
import at.released.weh.host.platform.linux.linkat
import platform.posix.errno

/**
 * Creates a hard link at [newPath] to the object named by [oldPath].
 * For relative paths, [oldBaseDirectoryFd] is the base for [oldPath] and
 * [newBaseDirectoryFd] is the base for [newPath].
 *
 * If the final component of [oldPath] is a symbolic link, [followSymlinks] selects
 * whether to link its target (`true`) or the symbolic link itself (`false`).
 */
internal fun linuxHardlink(
    oldBaseDirectoryFd: NativeDirectoryFd,
    oldPath: PosixRealPath,
    newBaseDirectoryFd: NativeDirectoryFd,
    newPath: PosixRealPath,
    followSymlinks: Boolean,
): Either<HardlinkError, Unit> =
    linkAt(oldBaseDirectoryFd, oldPath.kString, newBaseDirectoryFd, newPath, followSymlinks)

/**
 * Creates a hard link at [newPath] to the object identified by [source].
 * Uses `/proc/self/fd` to refer to that object without resolving its original path again.
 * The caller must keep [source] open until the operation completes.
 */
internal fun linuxHardlink(
    source: LinuxPathFd,
    newBaseDirectoryFd: NativeDirectoryFd,
    newPath: PosixRealPath,
): Either<HardlinkError, Unit> {
    // Before Linux 6.10, linkat(AT_EMPTY_PATH) returns ENOENT without CAP_DAC_READ_SEARCH,
    // even with unchanged credentials. Follow the procfs link to support unprivileged callers.
    return linkAt(
        NativeDirectoryFd.CURRENT_WORKING_DIRECTORY,
        "/proc/self/fd/${source.raw}",
        newBaseDirectoryFd,
        newPath,
        followSymlinks = true,
    )
}

private fun linkAt(
    oldBaseDirectoryFd: NativeDirectoryFd,
    oldPath: String,
    newBaseDirectoryFd: NativeDirectoryFd,
    newPath: PosixRealPath,
    followSymlinks: Boolean,
): Either<HardlinkError, Unit> {
    val resultCode = linkat(
        oldBaseDirectoryFd.linuxFd,
        oldPath,
        newBaseDirectoryFd.linuxFd,
        newPath.kString,
        if (followSymlinks) AT_SYMLINK_FOLLOW else 0,
    )
    return if (resultCode == 0) {
        Unit.right()
    } else {
        errno.errnoToHardlinkError().left()
    }
}
