/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.fdresource

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.linux.native.LinuxPathFd
import at.released.weh.filesystem.linux.native.ResolveModeFlag
import at.released.weh.filesystem.linux.native.linuxOpenParent
import at.released.weh.filesystem.linux.native.linuxOpenPath
import at.released.weh.filesystem.linux.native.restrictedResolveFlags
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.path.real.posix.PosixRealPath.PosixPathConverter
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.path.withResolvePathError
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.fdresource.PosixBaseDirectoryResolver
import at.released.weh.filesystem.posix.fdresource.PosixDirectoryChannel
import at.released.weh.filesystem.posix.nativefunc.posixClose

/**
 * Resolves guest paths for Linux file system operations. In restricted mode, each lookup
 * stays beneath its own base directory. In unrestricted mode, native calls can resolve
 * the full path directly.
 *
 * Use [withDirectoryEntry] to act on a name in a directory, [withPath] to act on the
 * object it identifies and [withOpenPath] for operations that open a file or directory.
 * Callbacks borrow descriptors only for the duration of the call.
 */
internal class LinuxPathResolver(
    private val baseDirectoryResolver: PosixBaseDirectoryResolver,
    private val isRootAccessAllowed: Boolean,
) {
    private val fileOpenResolveFlags = if (isRootAccessAllowed) {
        setOf(ResolveModeFlag.RESOLVE_NO_MAGICLINKS)
    } else {
        restrictedResolveFlags
    }
    private val pathFdResolveFlags = if (isRootAccessAllowed) emptySet() else restrictedResolveFlags

    /**
     * Supplies the directory and path for an operation such as `renameat` or `unlinkat`
     * that acts on the entry itself. [block] must not follow the final symbolic link.
     *
     * In restricted mode, `openat2` resolves the dirname and keeps it open while [block]
     * uses the basename. A direct child reuses [baseDirectory] without opening another fd.
     */
    inline fun <E : FileSystemOperationError, R : Any> withDirectoryEntry(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        errorMapper: (ResolvePathError) -> E,
        block: (base: NativeDirectoryFd, path: PosixRealPath) -> Either<E, R>,
    ): Either<E, R> = withBaseDirectory(baseDirectory, errorMapper) { base ->
        val realPath = PosixPathConverter.toRealPath(path)
        if (isRootAccessAllowed) {
            return@withBaseDirectory block(base.nativeFd, realPath)
        }
        val (dirname, basename) = splitEntry(realPath)
            .getOrElse { return@withBaseDirectory errorMapper(it).left() }
        if (dirname.kString == ".") {
            return@withBaseDirectory block(base.nativeFd, basename)
        }
        val parentFd = linuxOpenParent(base.nativeFd, dirname)
            .getOrElse { return@withBaseDirectory errorMapper(PathError.OtherOpenError(it)).left() }
        try {
            block(parentFd, basename)
        } finally {
            posixClose(parentFd)
        }
    }

    /**
     * Calls [onPath] with a base directory and a POSIX path when the native operation can
     * perform the lookup directly. In restricted mode, this requires [followSymlinks]
     * to be false and [path] to consist of a basename with an optional `./` prefix
     * (e.g. `file` or `./file`). The basename must be nonempty, contain no `/` and differ from `..`.
     *
     * Otherwise, `openat2` resolves the object and [onResolvedFd] borrows its descriptor.
     * The native operation must use that descriptor without looking up the name again.
     */
    inline fun <E : FileSystemOperationError, R : Any> withPath(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        followSymlinks: Boolean,
        errorMapper: (ResolvePathError) -> E,
        onPath: (base: NativeDirectoryFd, path: PosixRealPath, nativeFollowSymlinks: Boolean) -> Either<E, R>,
        onResolvedFd: (LinuxPathFd) -> Either<E, R>,
    ): Either<E, R> {
        return if (isRootAccessAllowed || (!followSymlinks && path.isSingleName())) {
            withBaseDirectory(baseDirectory, errorMapper) { base ->
                onPath(
                    base.nativeFd,
                    PosixPathConverter.toRealPath(path),
                    followSymlinks,
                )
            }
        } else {
            withResolvedPathFd(path, baseDirectory, followSymlinks, errorMapper, onResolvedFd)
        }
    }

    /**
     * The entire [path] is resolved with `openat2` and the resulting `O_PATH` descriptor
     * is passed to [block]. If [followSymlinks] is `false`, a symbolic link in the
     * final component is opened as a link. The descriptor is closed when [block] finishes.
     */
    inline fun <E : FileSystemOperationError, R : Any> withResolvedPathFd(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        followSymlinks: Boolean,
        errorMapper: (ResolvePathError) -> E,
        block: (LinuxPathFd) -> Either<E, R>,
    ): Either<E, R> = withBaseDirectory(baseDirectory, errorMapper) { base ->
        val fd = linuxOpenPath(
            base = base.nativeFd,
            path = PosixPathConverter.toRealPath(path),
            followSymlinks = followSymlinks,
            resolveFlags = pathFdResolveFlags,
        ).getOrElse { return@withBaseDirectory errorMapper(PathError.OtherOpenError(it)).left() }
        try {
            block(fd)
        } finally {
            fd.close()
        }
    }

    /**
     * Supplies the base channel, full path and resolution flags for `openat2`.
     * File and directory opens reject magic links even when root access is allowed.
     */
    inline fun <R : Any> withOpenPath(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        block: (
            base: PosixDirectoryChannel,
            path: PosixRealPath,
            resolveFlags: Set<ResolveModeFlag>,
        ) -> Either<OpenError, R>,
    ): Either<OpenError, R> = withBaseDirectory(baseDirectory, ResolvePathError::toResolveRelativePathErrors) { base ->
        block(base, PosixPathConverter.toRealPath(path), fileOpenResolveFlags)
    }

    private inline fun <E : FileSystemOperationError, R : Any> withBaseDirectory(
        directory: BaseDirectory,
        errorMapper: (ResolvePathError) -> E,
        block: (PosixDirectoryChannel) -> Either<E, R>,
    ): Either<E, R> = baseDirectoryResolver.getBaseDirectory(directory).mapLeft(errorMapper).flatMap(block)
}

private fun VirtualPath.isSingleName(): Boolean {
    val name = toString()
    return if (name.startsWith("./")) {
        name.length > 2 && name != "./.." && name.indexOf('/', startIndex = 2) == -1
    } else {
        name != ".." && '/' !in name
    }
}

/**
 * Splits a relative [path] into a dirname for `openat2` and a basename for the native operation.
 * The basename retains trailing slashes for `mkdir` and `rename`, e.g. `dir/sub/` yields `dir` and `sub/`.
 *
 * A final `..` is included in the dirname so that it is checked by
 * `RESOLVE_BENEATH`. For example, `dir/..` is split into `dir/..` and `.`.
 */
private fun splitEntry(path: PosixRealPath): Either<ResolvePathError, Pair<PosixRealPath, PosixRealPath>> = either {
    val name = path.kString
    if (name.startsWith('/')) {
        raise(PathError.AbsolutePath("Absolute path outside the base directory"))
    }

    val trimmed = name.trimEnd('/')
    val isParentRef = trimmed.substringAfterLast('/') == ".."
    val dirname = if (isParentRef) {
        trimmed
    } else {
        trimmed.substringBeforeLast(delimiter = '/', missingDelimiterValue = ".")
    }
    val basename = if (isParentRef) {
        "."
    } else {
        name.substring(trimmed.lastIndexOf('/') + 1)
    }
    PosixRealPath.create(dirname).withResolvePathError().bind() to
            PosixRealPath.create(basename).withResolvePathError().bind()
}
