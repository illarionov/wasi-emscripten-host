/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux

import arrow.core.Either
import arrow.core.left
import at.released.weh.filesystem.error.HardlinkError
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.linux.fdresource.LinuxPathResolver
import at.released.weh.filesystem.linux.native.linuxHardlink
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.path.virtual.VirtualPath.Companion.isDirectoryRequest
import at.released.weh.filesystem.posix.NativeDirectoryFd

/**
 * Creates a hard link to the source entry or its symlink target.
 * The destination always names a new entry in its parent directory.
 */
internal class LinuxHardlink(
    private val pathResolver: LinuxPathResolver,
) : FileSystemOperationHandler<Hardlink, HardlinkError, Unit> {
    override fun invoke(input: Hardlink): Either<HardlinkError, Unit> = when {
        input.oldPath.isDirectoryRequest() -> rejectDirectorySource(input)
        input.followSymlinks -> linkFollowingSymlinks(input)
        else -> linkDirectoryEntry(input)
    }

    private fun linkDirectoryEntry(input: Hardlink): Either<HardlinkError, Unit> =
        pathResolver.withDirectoryEntry(
            input.oldPath,
            input.oldBaseDirectory,
            ResolvePathError::toResolveRelativePathErrors,
        ) { sourceBase, source ->
            withDestination(input) { base, path ->
                linuxHardlink(sourceBase, source, base, path, followSymlinks = false)
            }
        }

    private fun linkFollowingSymlinks(input: Hardlink): Either<HardlinkError, Unit> =
        pathResolver.withPath(
            input.oldPath,
            input.oldBaseDirectory,
            followSymlinks = true,
            errorMapper = ResolvePathError::toResolveRelativePathErrors,
            onPath = { sourceBase, source, nativeFollowSymlinks ->
                withDestination(input) { base, path ->
                    linuxHardlink(sourceBase, source, base, path, nativeFollowSymlinks)
                }
            },
            onResolvedFd = { fd ->
                withDestination(input) { base, path -> linuxHardlink(fd, base, path) }
            },
        )

    private inline fun withDestination(
        input: Hardlink,
        block: (NativeDirectoryFd, PosixRealPath) -> Either<HardlinkError, Unit>,
    ): Either<HardlinkError, Unit> = pathResolver.withDirectoryEntry(
        input.newPath,
        input.newBaseDirectory,
        ResolvePathError::toResolveRelativePathErrors,
        block,
    )

    // A trailing slash requires a directory. Preserve lookup errors before rejecting the hard link.
    private fun rejectDirectorySource(input: Hardlink): Either<HardlinkError, Unit> =
        pathResolver.withResolvedPathFd(
            input.oldPath,
            input.oldBaseDirectory,
            input.followSymlinks,
            ResolvePathError::toResolveRelativePathErrors,
        ) { PermissionDenied("Cannot hard-link a directory").left() }
}
