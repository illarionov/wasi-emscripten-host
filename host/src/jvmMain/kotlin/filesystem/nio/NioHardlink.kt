/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.Exists
import at.released.weh.filesystem.error.HardlinkError
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.SymlinkError
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.ext.Os
import at.released.weh.filesystem.fdresource.nio.createSymlink
import at.released.weh.filesystem.fdresource.nio.readSymbolicLink
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.FileSystemLoopException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Paths
import kotlin.io.path.isDirectory
import kotlin.io.path.isSymbolicLink
import java.nio.file.Path as NioPath

internal class NioHardlink(
    private val fsState: NioFileSystemState,
) : FileSystemOperationHandler<Hardlink, HardlinkError, Unit> {
    // Files.createLink may follow the source symlink, as it does on macOS. Copy the symlink
    // in that case because its target may lie outside the guest root.
    // See [JDK-8344633](https://bugs.openjdk.org/browse/JDK-8344633).
    private val createLinkFollowSymlinks: Boolean =
        with(Os) { !isLinux && !isWindows } || fsState.javaFs !== FileSystems.getDefault()

    override fun invoke(input: Hardlink): Either<HardlinkError, Unit> = either {
        val oldPath = fsState.pathResolver.resolve(
            path = input.oldPath,
            baseDirectory = input.oldBaseDirectory,
            followSymlinks = input.followSymlinks,
        ).withResolvePathErrorAsCommonError().bind()

        val newPath = fsState.pathResolver.resolveEntry(
            path = input.newPath,
            baseDirectory = input.newBaseDirectory,
        ).withResolvePathErrorAsCommonError().bind()

        if (!input.followSymlinks && createLinkFollowSymlinks && oldPath.nio.isSymbolicLink()) {
            copySymlink(oldPath.nio, newPath.nio).bind()
        } else {
            createHardlink(
                oldPath.nio,
                newPath.nio,
                followSymlinks = input.followSymlinks && fsState.isRootAccessAllowed,
            ).bind()
        }
    }
}

private fun createHardlink(
    oldPath: NioPath,
    newPath: NioPath,
    followSymlinks: Boolean,
): Either<HardlinkError, Unit> {
    return Either.catch {
        // Restricted mode already resolves the source. In unrestricted mode, resolve it before Files.createLink.
        val source = if (followSymlinks) oldPath.toRealPath() else oldPath
        Files.createLink(newPath, source)
        Unit
    }.mapLeft { throwable ->
        when (throwable) {
            is UnsupportedOperationException -> NotSupported("Filesystem does not support hardlinks")
            is FileAlreadyExistsException -> Exists("Link path already exists")
            is AccessDeniedException -> AccessDenied("Permission denied")
            is NoSuchFileException -> NoEntry("Source or destination parent does not exist")
            is FileSystemLoopException -> TooManySymbolicLinks("Too many symbolic links")
            is FileSystemException -> {
                val otherFile = throwable.otherFile
                if (otherFile != null && Paths.get(otherFile).isDirectory(NOFOLLOW_LINKS)) {
                    PermissionDenied("Can not create hardlink to directory")
                } else {
                    IoError("Filesystem exception `${throwable.message}`")
                }
            }

            is IOException -> IoError("I/o exception `${throwable.message}`")
            else -> IoError("Other error `${throwable.message}`")
        }
    }
}

private fun copySymlink(
    oldSymlink: NioPath,
    newPath: NioPath,
): Either<HardlinkError, Unit> = either {
    val target = readSymbolicLink(oldSymlink).bind()
    createSymlink(newPath, target, allowAbsoluteOldPath = true).mapLeft { it.toHardlinkError() }.bind()
}

private fun SymlinkError.toHardlinkError(): HardlinkError = this as HardlinkError
