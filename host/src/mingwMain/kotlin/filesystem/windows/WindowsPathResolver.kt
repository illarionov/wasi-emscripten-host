/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import at.released.weh.ext.flatMapLeft
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.error.ResolveRelativePathErrors
import at.released.weh.filesystem.internal.FileDescriptorTable
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.INVALID_FD
import at.released.weh.filesystem.internal.fdresource.FdResource
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.windows.WindowsPathConverter
import at.released.weh.filesystem.path.real.windows.WindowsPathType
import at.released.weh.filesystem.path.real.windows.WindowsRealPath
import at.released.weh.filesystem.path.real.windows.getWindowsPathType
import at.released.weh.filesystem.path.real.windows.normalizeWindowsPath
import at.released.weh.filesystem.path.real.windows.nt.WindowsNtObjectManagerPath
import at.released.weh.filesystem.path.real.windows.nt.WindowsNtRelativePath
import at.released.weh.filesystem.path.real.windows.resolveRelativePath
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.path.virtual.VirtualPath.Companion.isDirectoryRequest
import at.released.weh.filesystem.path.withPathErrorAsCommonError
import at.released.weh.filesystem.path.withResolvePathError
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError
import at.released.weh.filesystem.windows.fdresource.WindowsDirectoryFdResource
import at.released.weh.filesystem.windows.fdresource.WindowsDirectoryFdResource.WindowsDirectoryChannel
import at.released.weh.filesystem.windows.nativefunc.open.AttributeDesiredAccess
import at.released.weh.filesystem.windows.nativefunc.open.useFileForAttributeAccess
import at.released.weh.filesystem.windows.nativefunc.open.withDirectoryEntry
import at.released.weh.filesystem.windows.nativefunc.open.withUnrestrictedDirectoryEntry
import at.released.weh.filesystem.windows.path.ResolverPath
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.filepath.GetFinalPathError
import at.released.weh.filesystem.windows.win32api.filepath.getFinalPath
import at.released.weh.filesystem.windows.win32api.filepath.toResolveRelativePathError
import at.released.weh.filesystem.windows.win32api.windowsDosPathNameToNtPathName
import kotlinx.atomicfu.locks.ReentrantLock
import kotlinx.atomicfu.locks.withLock
import platform.windows.HANDLE

internal class WindowsPathResolver(
    private val fileDescriptors: FileDescriptorTable<FdResource>,
    private val fdsLock: ReentrantLock,
    private var currentWorkingDirectoryFd: FileDescriptor,
    internal val withRootAccess: Boolean,
) {
    fun <E : FileSystemOperationError, R : Any> executeWithOpenFileHandle(
        baseDirectory: BaseDirectory,
        path: VirtualPath,
        followSymlinks: Boolean = true,
        access: AttributeDesiredAccess = AttributeDesiredAccess.READ_ONLY,
        errorMapper: (OpenError) -> E,
        block: (HANDLE) -> Either<E, R>,
    ): Either<E, R> {
        return getPath(baseDirectory, path)
            .mapLeft { errorMapper(it.toResolveRelativePathErrors()) }
            .flatMap { resolverPath: ResolverPath ->
                useFileForAttributeAccess(
                    path = resolverPath,
                    withRootAccess = withRootAccess,
                    followSymlinks = followSymlinks,
                    access = access,
                    errorMapper = errorMapper,
                    block = block,
                )
            }
    }

    /**
     * Keeps the resolved parent open while [block] creates or replaces its final entry.
     * The NT path contains only the basename and its parent handle.
     * [block] also receives whether the guest requested a directory with a trailing separator.
     */
    fun <R> withDirectoryEntry(
        directory: BaseDirectory,
        path: VirtualPath,
        block: (entry: NtPath.Relative, directoryRequested: Boolean) -> R,
    ): Either<ResolveRelativePathErrors, R> = either {
        return if (!withRootAccess) {
            val relative = getRelativePath(directory, path).withResolvePathErrorAsCommonError().bind()
            relative.withDirectoryEntry { entry -> block(entry, relative.path.isDirectoryRequest()) }
        } else {
            val ntPath = getUnrestrictedNtPath(directory, path).bind()
            ntPath.withUnrestrictedDirectoryEntry { entry -> block(entry, ntPath.pathString.endsWith('\\')) }
        }
    }

    private fun getUnrestrictedNtPath(
        directory: BaseDirectory,
        path: VirtualPath,
    ): Either<ResolveRelativePathErrors, NtPath> = either {
        val base = getBaseDirectory(directory).withResolvePathErrorAsCommonError().bind()
        val fullPath = if (base != null && getWindowsPathType(path.toString()) == WindowsPathType.RELATIVE) {
            val relative = normalizeWindowsPath(path.toString()).getOrNull()
            if (relative != null) {
                val name = WindowsNtRelativePath.create(relative).withPathErrorAsCommonError().bind()
                return@either NtPath.Relative(base.handle, name)
            }

            // Only unrestricted ".." above the supplied base needs its full name for DOS normalization.
            base.handle.getFinalPath().mapLeft(GetFinalPathError::toResolveRelativePathError).bind()
                .resolveRelativePath(path.toString()).withPathErrorAsCommonError().bind()
        } else {
            WindowsPathConverter.fromVirtualPath(path).withPathErrorAsCommonError().bind()
        }
        NtPath.Absolute(fullPath.toNtPath().withResolvePathErrorAsCommonError().bind())
    }

    private fun getRelativePath(
        directory: BaseDirectory,
        path: VirtualPath,
    ): Either<ResolvePathError, ResolverPath.RelativePath> = either {
        val relative = WindowsPathConverter.relativePathForLookup(path).withResolvePathError().bind()
        val base = getBaseDirectory(directory).bind() ?: raise(PathError.AbsolutePath("No base directory"))
        ResolverPath.RelativePath(base.handle, relative)
    }

    fun getPath(
        directory: BaseDirectory,
        path: VirtualPath,
    ): Either<ResolvePathError, ResolverPath> = either {
        if (!withRootAccess || directory is BaseDirectory.DirectoryFd) {
            return getRelativePath(directory, path)
        }

        val base = getBaseDirectory(directory).flatMapLeft { error ->
            if (error is PathError.FileDescriptorNotOpen) null.right() else error.left()
        }.bind()
        return if (base != null && getWindowsPathType(path.toString()) == WindowsPathType.RELATIVE) {
            WindowsPathConverter.relativePathForLookup(path).withResolvePathError()
                .map { ResolverPath.RelativePath(base.handle, it) }
        } else {
            WindowsPathConverter.fromVirtualPath(path).withResolvePathError()
                .flatMap { it.toNtPath() }
                .map(ResolverPath::AbsoluteNtPath)
        }
    }

    fun getBaseDirectory(
        directory: BaseDirectory,
    ): Either<ResolvePathError, WindowsDirectoryChannel?> = when (directory) {
        BaseDirectory.CurrentWorkingDirectory -> if (currentWorkingDirectoryFd != INVALID_FD) {
            getDirectoryChannel(currentWorkingDirectoryFd)
        } else {
            null.right()
        }

        is BaseDirectory.DirectoryFd -> getDirectoryChannel(directory.fd)
    }

    private fun getDirectoryChannel(fd: FileDescriptor): Either<ResolvePathError, WindowsDirectoryChannel> {
        return fdsLock.withLock {
            when (val fdResource = fileDescriptors[fd]) {
                null -> PathError.FileDescriptorNotOpen("Directory File descriptor $fd is not open").left()
                is WindowsDirectoryFdResource -> fdResource.channel.right()
                else -> PathError.NotDirectory("FD $fd is not a directory").left()
            }
        }
    }
}

internal fun WindowsRealPath.toNtPath(): Either<ResolvePathError, WindowsNtObjectManagerPath> {
    return windowsDosPathNameToNtPathName(this.kString)
}
