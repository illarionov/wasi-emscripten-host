/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("LAMBDA_IS_NOT_LAST_PARAMETER")

package at.released.weh.filesystem.posix.fdresource

import arrow.core.Either
import arrow.core.flatMap
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.posix.PosixRealPath.PosixPathConverter
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.posix.fdresource.FileSystemActionExecutor.EntryBlock
import at.released.weh.filesystem.posix.fdresource.FileSystemActionExecutor.PathBlock

/**
 * A [FileSystemActionExecutor] for unrestricted file system access on Apple platforms.
 * Passes the full path to the native operation. The operating system can follow intermediate
 * symlinks and parent references outside the base directory, even for operations that leave
 * the final symlink unresolved.
 *
 * Restricted mode uses [NonSystemFileSystemActionExecutor].
 */
internal class DirectFileSystemActionExecutor(
    private val baseDirectoryResolver: PosixBaseDirectoryResolver,
) : FileSystemActionExecutor {
    /**
     * Passes the full [path] and [followSymlinks] to [block] relative to [baseDirectory].
     */
    override fun <E : FileSystemOperationError, R : Any> executeWithPath(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        followSymlinks: Boolean,
        errorMapper: (ResolvePathError) -> E,
        block: PathBlock<E, R>,
    ): Either<E, R> = baseDirectoryResolver.getBaseDirectory(baseDirectory)
        .mapLeft(errorMapper)
        .flatMap { base -> block(PosixPathConverter.toRealPath(path), base, followSymlinks) }

    override fun <E : FileSystemOperationError, R : Any> executeWithEntry(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        errorMapper: (ResolvePathError) -> E,
        block: EntryBlock<E, R>,
    ): Either<E, R> = baseDirectoryResolver.getBaseDirectory(baseDirectory)
        .mapLeft(errorMapper)
        .flatMap { base -> block(PosixPathConverter.toRealPath(path), base) }
}
