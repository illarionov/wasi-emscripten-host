/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("LAMBDA_IS_NOT_LAST_PARAMETER")

package at.released.weh.filesystem.posix.fdresource

import arrow.core.Either
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.path.virtual.VirtualPath

/**
 * Prepares a base directory and path for a native file system operation.
 * Depending on the path resolution policy, the native call may receive the entire
 * path or just the basename relative to an open parent directory.
 */
internal interface FileSystemActionExecutor {
    /**
     * Runs [block] on the object identified by [path] relative to [baseDirectory].
     * [followSymlinks] selects the target of a final symlink when true and the link itself when false.
     * A trailing slash makes the preceding name an intermediate component, so `link/` always
     * requires traversal of the link to a directory.
     *
     * [block] receives the follow flag for the native call. It is false after manual resolution.
     */
    fun <E : FileSystemOperationError, R : Any> executeWithPath(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        followSymlinks: Boolean = true,
        errorMapper: (ResolvePathError) -> E,
        block: PathBlock<E, R>,
    ): Either<E, R>

    /**
     * Runs [block] on a directory entry for operations such as mkdir, rename and unlink.
     * The parent path may contain symlinks. The final name is preserved without following it.
     * For `name/`, the entry may be missing, but an existing entry must itself be a directory.
     */
    fun <E : FileSystemOperationError, R : Any> executeWithEntry(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        errorMapper: (ResolvePathError) -> E,
        block: EntryBlock<E, R>,
    ): Either<E, R>

    fun interface PathBlock<E : FileSystemOperationError, R : Any> {
        operator fun invoke(
            path: PosixRealPath,
            baseDirectory: PosixDirectoryChannel,
            nativeFollowSymlinks: Boolean,
        ): Either<E, R>
    }

    fun interface EntryBlock<E : FileSystemOperationError, R : Any> {
        operator fun invoke(
            path: PosixRealPath,
            baseDirectory: PosixDirectoryChannel,
        ): Either<E, R>
    }
}
