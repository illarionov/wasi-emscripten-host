/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.ext.Os
import at.released.weh.filesystem.fdresource.NioDirectoryFdResource
import at.released.weh.filesystem.fdresource.nio.readBasicAttributes
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.model.BaseDirectory.CurrentWorkingDirectory
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.PathError.FileDescriptorNotOpen
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.SymlinkResolver
import at.released.weh.filesystem.path.SymlinkResolver.Subcomponent
import at.released.weh.filesystem.path.SymlinkResolver.Subcomponent.Directory
import at.released.weh.filesystem.path.SymlinkResolver.Subcomponent.Symlink
import at.released.weh.filesystem.path.real.nio.NioPathConverter
import at.released.weh.filesystem.path.real.nio.NioRealPath
import at.released.weh.filesystem.path.real.nio.NioRealPath.NioRealPathFactory
import at.released.weh.filesystem.path.real.windows.WindowsPathConverter
import at.released.weh.filesystem.path.real.windows.WindowsPathType
import at.released.weh.filesystem.path.real.windows.getWindowsPathType
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.path.virtual.VirtualPath.Companion.isDirectoryRequest
import at.released.weh.filesystem.path.withResolvePathError
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.NotLinkException
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readAttributes
import kotlin.io.path.readSymbolicLink

internal class JvmPathResolver(
    private val javaFs: java.nio.file.FileSystem,
    private var currentWorkingDirectoryFd: FileDescriptor,
    private val fsState: NioFileSystemState,
    private val pathConverter: NioPathConverter = NioPathConverter(javaFs),
    private val pathFactory: NioRealPathFactory = NioRealPathFactory(javaFs),
) {
    /** Resolves the parent while keeping the basename for mkdir, rename and other entry operations. */
    fun resolveEntry(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
    ): Either<ResolvePathError, NioRealPath> {
        val entry = resolve(path, baseDirectory, followSymlinks = false, preserveBasename = true)
        if (!path.isNioDirectoryRequest()) {
            return entry
        }
        // NIO drops trailing slashes. Only a directory or a name available for creation is valid here.
        return entry.flatMap {
            if (it.nio.exists(NOFOLLOW_LINKS) && !it.nio.isDirectory(NOFOLLOW_LINKS)) {
                PathError.NotDirectory("Expected a directory entry").left()
            } else {
                it.right()
            }
        }
    }

    fun resolve(
        path: VirtualPath,
        baseDirectory: BaseDirectory,
        followSymlinks: Boolean,
        preserveBasename: Boolean = false,
    ): Either<ResolvePathError, NioRealPath> {
        val baseDirectoryPath = getBaseDirectory(baseDirectory).flatMap { directoryChannel ->
            val basePath = directoryChannel.path
                ?: return@flatMap PathError.OtherOpenError(NoEntry("Base directory was removed")).left()
            val attributes = basePath.nio.readBasicAttributes(followSymlinks).getOrNull()
            when {
                directoryChannel.fileKey != null && attributes?.fileKey() != directoryChannel.fileKey ->
                    PathError.OtherOpenError(NoEntry("Base directory was replaced")).left()

                attributes?.isDirectory != true -> PathError.NotDirectory("Base path `$path` is not a directory").left()
                else -> basePath.right()
            }
        }

        return if (fsState.isRootAccessAllowed) {
            Either.zipOrAccumulate(
                { _, nioPathError -> nioPathError },
                baseDirectoryPath,
                pathConverter.toRealPath(path).withResolvePathError(),
            ) { base, subPath -> base to subPath }
                .flatMap { (base, subPath) ->
                    val resolved = pathFactory.create(base.nio.resolve(subPath.nio).normalize())
                    // Entry operations must match open descriptors even through an alias of the parent.
                    if (preserveBasename) {
                        resolved.canonicalPath(preserveBasename = true).right()
                    } else {
                        resolved.right()
                    }
                }
        } else {
            baseDirectoryPath.flatMap { base: NioRealPath ->
                // Split on both Windows separators before expanding symlinks and processing "..".
                val relativePath = if (Os.isWindows) {
                    WindowsPathConverter
                        .relativePathForLookup(path)
                        .withResolvePathError()
                        .getOrElse {
                            return@flatMap it.left()
                        }
                } else {
                    path
                }
                NioSymlinkResolver(
                    base = base,
                    path = relativePath,
                    followBasenameSymlink = followSymlinks,
                    preserveBasename = preserveBasename,
                ).resolve()
            }
        }
    }

    fun getBaseDirectory(
        directory: BaseDirectory,
    ): Either<ResolvePathError, NioDirectoryFdResource> = when (directory) {
        CurrentWorkingDirectory -> getDirectoryChannel(currentWorkingDirectoryFd)
        is DirectoryFd -> getDirectoryChannel(directory.fd)
    }

    private fun getDirectoryChannel(fd: FileDescriptor): Either<ResolvePathError, NioDirectoryFdResource> {
        return when (val fdResource = fsState.get(fd)) {
            null -> FileDescriptorNotOpen("Directory File descriptor $fd is not open").left()
            !is NioDirectoryFdResource -> PathError.NotDirectory("Not a directory").left()
            else -> fdResource.right()
        }
    }

    /**
     * Checks whether following this entry could bypass restricted path resolution.
     * NIO reports junctions as "other" and some JDKs also report them as directories.
     * Without a reparse tag we cannot distinguish a junction from other special entries.
     */
    fun isRestrictedRedirect(attributes: BasicFileAttributes?): Boolean =
        !fsState.isRootAccessAllowed && Os.isWindows && attributes?.isOther == true && !attributes.isSymbolicLink

    private inner class NioSymlinkResolver(
        base: NioRealPath,
        path: VirtualPath,
        private val followBasenameSymlink: Boolean,
        preserveBasename: Boolean,
    ) {
        private val resolver: SymlinkResolver<NioRealPath> = SymlinkResolver(
            base = Directory(base),
            path = path,
            followBasenameSymlink = followBasenameSymlink,
            preserveBasename = preserveBasename,
            openFunction = ::nioOpen,
            closeFunction = { Unit.right() },
        )

        fun resolve(): Either<ResolvePathError, NioRealPath> {
            return resolver.resolve().map { it.handle }
        }

        private fun nioOpen(
            base: Directory<NioRealPath>,
            component: String,
            isBasename: Boolean,
        ): Either<OpenError, Subcomponent<NioRealPath>> = Either.catch {
            // Path.resolve can switch drives even for a component inside a relative symlink target.
            if (Os.isWindows && getWindowsPathType(component) != WindowsPathType.RELATIVE) {
                throw OpenErrorException(NotCapable("Expected a relative path component"))
            }

            val nio = if (component == ".") {
                base.handle.nio
            } else {
                base.handle.nio.resolve(component)
            }
            val path = pathFactory.create(nio)
            if (isBasename && !followBasenameSymlink) {
                return@catch Subcomponent.Other(path)
            }

            val attributes = try {
                nio.readAttributes<BasicFileAttributes>(NOFOLLOW_LINKS)
            } catch (missing: NoSuchFileException) {
                // The caller may be creating the final entry.
                if (isBasename) return@catch Subcomponent.Other(path)
                throw missing
            }
            when {
                attributes.isSymbolicLink -> {
                    val target = pathConverter.toVirtualPath(pathFactory.create(nio.readSymbolicLink())).getOrElse {
                        throw OpenErrorException(InvalidArgument("Can not convert symlink to virtual path"))
                    }
                    Symlink(path, target)
                }

                isRestrictedRedirect(attributes) ->
                    throw OpenErrorException(NotCapable("Cannot traverse this reparse point"))

                attributes.isDirectory -> Directory(path)
                else -> Subcomponent.Other(path)
            }
        }.mapLeft(::toOpenError)

        private fun toOpenError(throwable: Throwable): OpenError = when (throwable) {
            is OpenErrorException -> throwable.openError
            is UnsupportedOperationException -> InvalidArgument("Operation not supported")
            is InvalidPathException -> InvalidArgument("Invalid path component")
            is NoSuchFileException -> NoEntry("File not found")
            is AccessDeniedException -> AccessDenied("Permission denied")
            is NotLinkException -> InvalidArgument("Not a symlink")
            is IOException -> IoError("I/O error while reading path")
            is SecurityException -> AccessDenied("Permission denied")
            else -> throw IllegalStateException("Unexpected error", throwable)
        }
    }

    private class OpenErrorException(val openError: OpenError) : IOException(openError.message)
}

internal fun VirtualPath.isNioDirectoryRequest(): Boolean =
    isDirectoryRequest() || (Os.isWindows && toString().endsWith('\\'))
