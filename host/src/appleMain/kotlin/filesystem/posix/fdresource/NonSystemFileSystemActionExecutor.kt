/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("LAMBDA_IS_NOT_LAST_PARAMETER")

package at.released.weh.filesystem.posix.fdresource

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import at.released.weh.ext.flatMapLeft
import at.released.weh.filesystem.error.CloseError
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.Mfile
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.error.ReadLinkError
import at.released.weh.filesystem.error.StatError
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.model.Filetype.DIRECTORY
import at.released.weh.filesystem.model.Filetype.SYMBOLIC_LINK
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.SymlinkResolver
import at.released.weh.filesystem.path.SymlinkResolver.Subcomponent
import at.released.weh.filesystem.path.SymlinkResolver.Subcomponent.Directory
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.path.real.posix.PosixRealPath.PosixPathConverter
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.path.withPathErrorAsCommonError
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.fdresource.FileSystemActionExecutor.EntryBlock
import at.released.weh.filesystem.posix.fdresource.FileSystemActionExecutor.PathBlock
import at.released.weh.filesystem.posix.nativefunc.posixClose
import platform.posix.dup
import at.released.weh.filesystem.error.IoError as FileSystemIoError

/**
 * Implementation of FileSystemActionExecutor that uses manual path resolution with symlink expansion for environments
 * where RESOLVE_BENEATH is not available.
 *
 * The native operation receives the basename relative to the resolved parent directory.
 */
internal class NonSystemFileSystemActionExecutor(
    private val baseDirectoryResolver: PosixBaseDirectoryResolver,
    private val openDirectoryFunction: (
        base: NativeDirectoryFd,
        path: PosixRealPath,
        isBasename: Boolean,
    ) -> Either<OpenError, NativeDirectoryFd>,
    private val statFunction: (base: NativeDirectoryFd, path: PosixRealPath) -> Either<StatError, StructStat>,
    private val readLinkFunction: (
        base: NativeDirectoryFd,
        path: PosixRealPath,
        initialBufSize: Int,
    ) -> Either<ReadLinkError, PosixRealPath>,
) : FileSystemActionExecutor {
    override fun <E : FileSystemOperationError, R : Any> executeWithPath(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        followSymlinks: Boolean,
        errorMapper: (ResolvePathError) -> E,
        block: PathBlock<E, R>,
    ): Either<E, R> = withResolvedPath(
        baseDirectory,
        errorMapper,
        resolve = { base -> createResolver(base, path, followSymlinks).resolve() },
    ) { realPath, directory ->
        block(realPath, directory, false)
    }

    override fun <E : FileSystemOperationError, R : Any> executeWithEntry(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        errorMapper: (ResolvePathError) -> E,
        block: EntryBlock<E, R>,
    ): Either<E, R> = withResolvedPath(
        baseDirectory,
        errorMapper,
        resolve = { base ->
            createResolver(base, path, followSymlinks = false, preserveBasename = true).resolve()
        },
        block = block::invoke,
    )

    private inline fun <E : FileSystemOperationError, R : Any> withResolvedPath(
        baseDirectory: BaseDirectory,
        errorMapper: (ResolvePathError) -> E,
        resolve: (NativeDirectoryFd) -> Either<ResolvePathError, Subcomponent<OpenComponent>>,
        block: (PosixRealPath, PosixDirectoryChannel) -> Either<E, R>,
    ): Either<E, R> {
        val base = baseDirectoryResolver.getBaseDirectory(baseDirectory).getOrElse { return errorMapper(it).left() }
        val handle = resolve(base.nativeFd).getOrElse { return errorMapper(it).left() }.handle
        return try {
            val directory = base.copy(nativeFd = handle.descriptor)
            block(handle.fileBasename ?: POSIX_PATH_CURRENT_DIR, directory)
        } finally {
            if (handle.descriptor != base.nativeFd) {
                posixClose(handle.descriptor)
            }
        }
    }

    private fun createResolver(
        base: NativeDirectoryFd,
        path: VirtualPath,
        followSymlinks: Boolean,
        preserveBasename: Boolean = false,
    ): SymlinkResolver<OpenComponent> = SymlinkResolver(
        base = Directory(OpenComponent(base, null)),
        path = path,
        followBasenameSymlink = followSymlinks,
        preserveBasename = preserveBasename,
        openFunction = { directory, component, isBasename ->
            openComponent(directory, component, isBasename, followSymlinks)
        },
        closeFunction = ::close,
    )

    private fun openComponent(
        base: Directory<OpenComponent>,
        component: String,
        isBasename: Boolean,
        followSymlinks: Boolean,
    ): Either<OpenError, Subcomponent<OpenComponent>> {
        val baseFd: NativeDirectoryFd = base.handle.descriptor
        val componentAsPath = PosixRealPath.create(component).withPathErrorAsCommonError().getOrElse {
            return it.left()
        }

        return when {
            !isBasename -> openNonBasenameComponent(baseFd, componentAsPath)
            component.endsWith('/') -> openDirectoryEntry(baseFd, componentAsPath)
            else -> openBasenameComponent(baseFd, componentAsPath, followSymlinks)
        }
    }

    private fun openDirectoryEntry(
        base: NativeDirectoryFd,
        path: PosixRealPath,
    ): Either<OpenError, Subcomponent<OpenComponent>> = either {
        // Check the entry without '/' so the kernel cannot follow a link during the check.
        val basename = PosixRealPath.create(path.kString.dropLast(1)).withPathErrorAsCommonError().bind()
        val stat = statFunction(base, basename).getOrElse {
            if (it !is NoEntry) raise(it.toOpenError())
            null // mkdir and rename can create the entry.
        }
        if (stat != null && stat.type != DIRECTORY) {
            raise(NotDirectory("Expected a directory entry"))
        }
        openOtherSubcomponent(base, path).bind()
    }

    private fun openNonBasenameComponent(
        base: NativeDirectoryFd,
        componentAsPath: PosixRealPath,
    ): Either<OpenError, Subcomponent<OpenComponent>> {
        return openDirectoryFunction(base, componentAsPath, false)
            .map { newDirectoryFd -> Directory(OpenComponent(newDirectoryFd, null)) }
            .flatMapLeft { directoryOpenError: OpenError ->
                when (directoryOpenError) {
                    is NotDirectory, is TooManySymbolicLinks -> readSubcomponentNonDirectory(base, componentAsPath)
                    else -> directoryOpenError.left()
                }
            }
    }

    private fun readSubcomponentNonDirectory(
        base: NativeDirectoryFd,
        path: PosixRealPath,
    ): Either<OpenError, Subcomponent<OpenComponent>> = statFunction(base, path)
        .mapLeft { it.toOpenError() }
        .flatMap { stat ->
            when (stat.type) {
                DIRECTORY -> IoError("File type changed during resolving").left()
                SYMBOLIC_LINK -> openSymbolicLinkSubcomponent(base, path, stat.size.toInt())
                else -> NotDirectory("A path component is not a directory").left()
            }
        }

    private fun openBasenameComponent(
        base: NativeDirectoryFd,
        componentAsPath: PosixRealPath,
        followSymlinks: Boolean,
    ): Either<OpenError, Subcomponent<OpenComponent>> = if (!followSymlinks) {
        openOtherSubcomponent(base, componentAsPath)
    } else {
        statFunction(base, componentAsPath)
            .fold(
                ifLeft = { statError ->
                    if (statError is NoEntry) {
                        openOtherSubcomponent(base, componentAsPath)
                    } else {
                        statError.toOpenError().left()
                    }
                },
                ifRight = { stat ->
                    if (stat.type == SYMBOLIC_LINK) {
                        openSymbolicLinkSubcomponent(base, componentAsPath, stat.size.toInt())
                    } else {
                        openOtherSubcomponent(base, componentAsPath)
                    }
                },
            )
    }

    private fun openSymbolicLinkSubcomponent(
        base: NativeDirectoryFd,
        componentAsPath: PosixRealPath,
        initialBufferSize: Int,
    ): Either<OpenError, Subcomponent.Symlink<OpenComponent>> = either {
        val target: VirtualPath = readLinkFunction(base, componentAsPath, initialBufferSize)
            .mapLeft<OpenError>(ReadLinkError::toOpenError)
            .map(PosixPathConverter::toVirtualPath)
            .bind()
        val newfd = dupfd(base).bind()
        Subcomponent.Symlink(OpenComponent(newfd, componentAsPath), target)
    }

    private fun openOtherSubcomponent(
        base: NativeDirectoryFd,
        componentAsPath: PosixRealPath,
    ): Either<OpenError, Subcomponent.Other<OpenComponent>> = dupfd(base).map { newfd: NativeDirectoryFd ->
        Subcomponent.Other(OpenComponent(newfd, componentAsPath))
    }

    private fun close(
        component: Subcomponent<OpenComponent>,
    ): Either<CloseError, Unit> = posixClose(component.handle.descriptor)

    private fun dupfd(fd: NativeDirectoryFd): Either<Mfile, NativeDirectoryFd> {
        val newfd = dup(fd.raw)
        return if (newfd != -1) {
            NativeDirectoryFd(newfd).right()
        } else {
            Mfile("Can not dup fd").left()
        }
    }
}

private data class OpenComponent(
    val descriptor: NativeDirectoryFd,
    val fileBasename: PosixRealPath?,
)

private val POSIX_PATH_CURRENT_DIR = PosixRealPath.create(".").getOrElse { error("Can not create path") }

private fun StatError.toOpenError(): OpenError = if (this is OpenError) {
    this
} else {
    FileSystemIoError(this.message)
}

private fun ReadLinkError.toOpenError(): OpenError = if (this is OpenError) {
    this
} else {
    FileSystemIoError(this.message)
}
