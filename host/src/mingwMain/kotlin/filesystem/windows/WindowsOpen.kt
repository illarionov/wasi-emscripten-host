/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.fdrights.FdRightsBlock.Companion.DIRECTORY_BASE_RIGHTS_BLOCK
import at.released.weh.filesystem.fdrights.getChildDirectoryRights
import at.released.weh.filesystem.fdrights.getChildFileRights
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.internal.fdresource.FdResource
import at.released.weh.filesystem.internal.op.checkOpenFlags
import at.released.weh.filesystem.internal.op.readdir.DirectoryMapping
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.path.virtual.VirtualPath.Companion.isDirectoryRequest
import at.released.weh.filesystem.windows.fdresource.WindowsDirectoryFdResource
import at.released.weh.filesystem.windows.fdresource.WindowsDirectoryFdResource.WindowsDirectoryChannel
import at.released.weh.filesystem.windows.fdresource.WindowsFileFdResource
import at.released.weh.filesystem.windows.fdresource.WindowsFileFdResource.WindowsFileChannel
import at.released.weh.filesystem.windows.fdresource.WindowsFileSystemState
import at.released.weh.filesystem.windows.nativefunc.open.FileDirectoryHandle
import at.released.weh.filesystem.windows.nativefunc.open.FileDirectoryHandle.Directory
import at.released.weh.filesystem.windows.nativefunc.open.FileDirectoryHandle.File
import at.released.weh.filesystem.windows.nativefunc.open.windowsOpenFileOrDirectory

internal class WindowsOpen(
    private val fsState: WindowsFileSystemState,
    private val pathResolver: WindowsPathResolver = fsState.pathResolver,
) : FileSystemOperationHandler<Open, OpenError, FileDescriptor> {
    override fun invoke(input: Open): Either<OpenError, FileDescriptor> {
        checkOpenFlags(input.openFlags, input.rights, input.path.isDirectoryRequest()).onLeft { return it.left() }
        return fsState.openResource { open(input) }
    }

    private fun open(input: Open): Either<OpenError, FdResource> {
        val base = pathResolver.getBaseDirectory(input.baseDirectory)
            .getOrElse { return it.toResolveRelativePathErrors().left() }

        val path = pathResolver.getPath(input.baseDirectory, input.path)
            .getOrElse { return it.toResolveRelativePathErrors().left() }

        return windowsOpenFileOrDirectory(
            path = path,
            withRootAccess = pathResolver.withRootAccess,
            flags = input.openFlags,
            fdFlags = input.fdFlags,
        ).map { opened -> opened.toResource(base, input) }
    }

    private fun FileDirectoryHandle.toResource(
        base: WindowsDirectoryChannel?,
        input: Open,
    ): FdResource {
        val baseRights = base?.rights ?: DIRECTORY_BASE_RIGHTS_BLOCK
        return when (this) {
            is File -> WindowsFileFdResource(
                WindowsFileChannel(
                    handle = handle,
                    isInAppendMode = isInAppendMode,
                    rights = baseRights.getChildFileRights(input.rights),
                ),
            )

            is Directory -> {
                // Resolve the mapping while the base handle is still open.
                val mapping = when {
                    base != null -> base.mapping
                    pathResolver.withRootAccess -> DirectoryMapping.Unrestricted
                    else -> DirectoryMapping.UnknownRoot
                }
                WindowsDirectoryFdResource(
                    WindowsDirectoryChannel(
                        handle = handle,
                        isPreopened = false,
                        mapping = lazyOf(mapping),
                        rights = baseRights.getChildDirectoryRights(input.rights),
                        virtualPath = input.path,
                    ),
                    directoryCursor = fsState.directoryCursors.Slot(),
                )
            }
        }
    }
}
