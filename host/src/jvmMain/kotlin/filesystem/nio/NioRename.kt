/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import at.released.weh.filesystem.error.DirectoryNotEmpty
import at.released.weh.filesystem.error.Exists
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.RenameError
import at.released.weh.filesystem.ext.Os
import at.released.weh.filesystem.fdresource.NioFdResource
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.path.real.nio.NioRealPath
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import kotlin.concurrent.withLock
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

internal class NioRename(
    private val fsState: NioFileSystemState,
) : FileSystemOperationHandler<Rename, RenameError, Unit> {
    override fun invoke(input: Rename): Either<RenameError, Unit> = either {
        val oldPath: NioRealPath
        val newPath: NioRealPath
        val oldFdResource: NioFdResource?
        val newFdResource: NioFdResource?

        fsState.fdsLock.withLock {
            oldPath = fsState.pathResolver.resolveEntry(
                path = input.oldPath,
                baseDirectory = input.oldBaseDirectory,
            ).withResolvePathErrorAsCommonError().bind()

            newPath = fsState.pathResolver.resolveEntry(
                path = input.newPath,
                baseDirectory = input.newBaseDirectory,
            ).withResolvePathErrorAsCommonError().bind()

            oldFdResource = fsState.findUnsafe(oldPath)
            newFdResource = fsState.findUnsafe(newPath)
        }

        if (newFdResource != null) {
            raise(PermissionDenied("Can not rename to opened file or directory"))
        }

        rename(oldPath, newPath).bind()

        oldFdResource?.updatePath(newPath, input.newPath)
    }

    private fun rename(
        oldPath: NioRealPath,
        newPath: NioRealPath,
    ): Either<RenameError, Path> {
        val oldNioPath = oldPath.nio
        val newNioPath = newPath.nio

        return when {
            oldNioPath == newNioPath && oldNioPath.exists(NOFOLLOW_LINKS) -> newNioPath.right()

            oldNioPath.isDirectory(NOFOLLOW_LINKS) &&
                newNioPath.exists(NOFOLLOW_LINKS) && !newNioPath.isDirectory(NOFOLLOW_LINKS) ->
                NotDirectory("Can not rename directory to non-directory").left()

            oldNioPath.exists(NOFOLLOW_LINKS) &&
                !oldNioPath.isDirectory(NOFOLLOW_LINKS) && newNioPath.isDirectory(NOFOLLOW_LINKS) ->
                PathIsDirectory("Can not rename non-directory to directory").left()

            else -> Either.catch {
                Files.move(oldNioPath, newNioPath, ATOMIC_MOVE)
            }.mapLeft {
                when (it) {
                    is AtomicMoveNotSupportedException, is UnsupportedOperationException ->
                        NotSupported("Atomic rename is not supported: ${it.message}")

                    is DirectoryNotEmptyException -> DirectoryNotEmpty("Destination directory is not empty")
                    is IOException -> it.toRenameError(oldNioPath, newNioPath)
                    else -> IoError("Other error `${it.message}`")
                }
            }
        }
    }
}

private fun IOException.toRenameError(
    source: Path,
    target: Path,
): RenameError {
    // Some providers report a non-empty destination directory as a generic IOException for atomic moves.
    if (source.isDirectory(NOFOLLOW_LINKS) && target.isDirectory(NOFOLLOW_LINKS)) {
        val targetHasEntries = Either.catch {
            Files.newDirectoryStream(target).use { it.iterator().hasNext() }
        }.getOrNull()
        if (targetHasEntries == true) {
            return DirectoryNotEmpty("Destination directory is not empty")
        }

        // The default Windows provider cannot atomically replace an existing directory.
        if (Os.isWindows && target.fileSystem === FileSystems.getDefault()) {
            return NotSupported("Atomic replacement of an existing directory is not supported")
        }
    }
    return if (this is FileAlreadyExistsException) {
        Exists("Destination path already exists")
    } else {
        IoError("I/O error: ${this.message}")
    }
}
