/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.SymlinkError
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.op.symlink.Symlink
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.real.windows.WindowsPathConverter
import at.released.weh.filesystem.path.real.windows.WindowsPathConverter.normalizeVirtualPathSlashes
import at.released.weh.filesystem.path.real.windows.WindowsPathType.RELATIVE
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.windows.nativefunc.open.AttributeDesiredAccess.READ_ONLY
import at.released.weh.filesystem.windows.win32api.SymlinkType
import at.released.weh.filesystem.windows.win32api.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.windows.win32api.SymlinkType.SYMLINK_TO_FILE
import at.released.weh.filesystem.windows.win32api.fileinfo.getFileAttributeTagInfo
import at.released.weh.filesystem.windows.win32api.windowsCreateSymbolicLink

internal class WindowsSymlink(
    private val pathResolver: WindowsPathResolver,
) : FileSystemOperationHandler<Symlink, SymlinkError, Unit> {
    override fun invoke(input: Symlink): Either<SymlinkError, Unit> = either {
        val oldRealPath = WindowsPathConverter.fromVirtualPath(input.oldPath, normalize = false)
            .mapLeft { it.toResolveRelativePathErrors() }
            .bind()
        if (!input.allowAbsoluteOldPath && oldRealPath.type != RELATIVE) {
            raise(InvalidArgument("Link destination should be relative"))
        }
        val lookupPath = if (oldRealPath.type == RELATIVE) {
            input.relativeTargetPath().mapLeft { it.toResolveRelativePathErrors() }.bind()
        } else {
            input.oldPath
        }

        pathResolver.withDirectoryEntry(input.newPathBaseDirectory, input.newPath) { entry, directoryRequested ->
            if (directoryRequested) raise(NotDirectory("A symbolic link requires an entry name"))
            val type = getSymlinkType(input.newPathBaseDirectory, lookupPath)
            windowsCreateSymbolicLink(oldRealPath, entry, type).bind()
        }.bind()
    }

    /** Builds the lookup path relative to the base directory, preserving the target stored in the link. */
    private fun Symlink.relativeTargetPath(): Either<PathError, VirtualPath> {
        val link = normalizeVirtualPathSlashes(newPath.toString())
        val parent = link.substringBeforeLast('/', missingDelimiterValue = "")
        val target = normalizeVirtualPathSlashes(oldPath.toString())
        // Leave ".." for the resolver so that intermediate symlinks are followed first.
        return VirtualPath.create(if (parent.isEmpty()) target else "$parent/$target")
    }

    private fun getSymlinkType(base: BaseDirectory, lookupPath: VirtualPath): SymlinkType {
        return pathResolver.executeWithOpenFileHandle<FileSystemOperationError, SymlinkType>(
            baseDirectory = base,
            path = lookupPath,
            followSymlinks = false,
            access = READ_ONLY,
            errorMapper = { it },
        ) { handle ->
            handle.getFileAttributeTagInfo().map { info ->
                if (info.fileAttributes.isDirectory) SYMLINK_TO_DIRECTORY else SYMLINK_TO_FILE
            }
        }.getOrElse {
            // WASI supplies no type for a missing or inaccessible target. Windows requires one.
            SYMLINK_TO_FILE
        }
    }
}
