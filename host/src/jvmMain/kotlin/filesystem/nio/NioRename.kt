/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.DirectoryNotEmpty
import at.released.weh.filesystem.error.Exists
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.RenameError
import at.released.weh.filesystem.ext.Os
import at.released.weh.filesystem.fdresource.nio.readBasicAttributes
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

internal class NioRename(
    private val fsState: NioFileSystemState,
) : FileSystemOperationHandler<Rename, RenameError, Unit> {
    override fun invoke(input: Rename): Either<RenameError, Unit> = either {
        val oldPath = fsState.pathResolver.resolveEntry(
            path = input.oldPath,
            baseDirectory = input.oldBaseDirectory,
        ).withResolvePathErrorAsCommonError().bind()
        val newPath = fsState.pathResolver.resolveEntry(
            path = input.newPath,
            baseDirectory = input.newBaseDirectory,
        ).withResolvePathErrorAsCommonError().bind()

        val source = oldPath.nio.readBasicAttributes(followSymlinks = false).getOrNull()
        if (oldPath == newPath && source != null) return@either

        val target = newPath.nio.readBasicAttributes(followSymlinks = false).getOrNull()
        // Checking whether the destination directory is empty would follow a junction.
        if (fsState.pathResolver.isRestrictedRedirect(target)) {
            raise(NotCapable("Cannot inspect a redirected directory"))
        }
        if (source != null && target != null) {
            // Windows can remove the source name when replacing another hard link to the same file.
            // isSameFile follows symbolic links, so only compare regular files.
            if (Os.isWindows && source.isRegularFile && target.isRegularFile) {
                if (isSameFile(oldPath.nio, newPath.nio).bind()) return@either
            }
            if (source.isDirectory != target.isDirectory) {
                if (source.isDirectory) {
                    raise(NotDirectory("Can not rename directory to non-directory"))
                }
                raise(PathIsDirectory("Can not rename non-directory to directory"))
            }
        }

        moveAtomically(oldPath.nio, newPath.nio).bind()

        // Renaming one hard link over another to the same file can leave both names in place.
        if (target == null || !oldPath.nio.exists(NOFOLLOW_LINKS)) {
            fsState.onRename(oldPath, newPath)
        }
    }
}

private fun isSameFile(source: Path, target: Path): Either<RenameError, Boolean> = Either.catch {
    Files.isSameFile(source, target)
}.mapLeft {
    if (it is IOException) it.toRenameError(source, target) else IoError("Cannot compare files: $it")
}

private fun moveAtomically(source: Path, target: Path): Either<RenameError, Path> = Either.catch {
    Files.move(source, target, ATOMIC_MOVE)
}.mapLeft {
    when (it) {
        is AtomicMoveNotSupportedException, is UnsupportedOperationException ->
            NotSupported("Atomic rename is not supported: ${it.message}")

        is DirectoryNotEmptyException -> DirectoryNotEmpty("Destination directory is not empty")
        is IOException -> it.toRenameError(source, target)
        else -> IoError("Other error `$it`")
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
    return when (this) {
        is FileAlreadyExistsException -> Exists("Destination path already exists")
        is AccessDeniedException -> AccessDenied("Cannot rename file or directory, access denied")
        else -> IoError("I/O error: ${this.message}")
    }
}
