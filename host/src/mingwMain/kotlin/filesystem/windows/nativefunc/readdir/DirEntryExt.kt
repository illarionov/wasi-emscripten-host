/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.nativefunc.readdir

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.Raise
import arrow.core.raise.either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.ReadDirError
import at.released.weh.filesystem.error.StatError
import at.released.weh.filesystem.internal.op.readdir.DirectoryParent
import at.released.weh.filesystem.internal.op.readdir.readEntry
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.windows.WindowsRealPath
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.windows.nativefunc.open.useFileForAttributeAccess
import at.released.weh.filesystem.windows.path.ResolverPath
import at.released.weh.filesystem.windows.win32api.ext.fromAttributes
import at.released.weh.filesystem.windows.win32api.ext.get64bitInode
import at.released.weh.filesystem.windows.win32api.fileinfo.getFileIdInfo
import at.released.weh.filesystem.windows.win32api.model.FileAttributes
import at.released.weh.filesystem.windows.win32api.model.ReparseTag
import at.released.weh.filesystem.windows.win32api.windowsDosPathNameToNtPathName
import kotlinx.cinterop.toKStringFromUtf16
import platform.windows.HANDLE
import platform.windows.WIN32_FIND_DATAW

internal fun readDirEntry(
    rootdir: HANDLE,
    rootdirPath: WindowsRealPath,
    data: WIN32_FIND_DATAW,
    directoryParent: DirectoryParent,
): Either<ReadDirError, DirEntry?> = either {
    val fileName = data.cFileName.toKStringFromUtf16()
    directoryParent.readEntry(fileName, 0) {
        readHostDirEntry(rootdir, rootdirPath, data, fileName) ?: return@either null
    }
}

private fun Raise<ReadDirError>.readHostDirEntry(
    rootdir: HANDLE,
    rootdirPath: WindowsRealPath,
    data: WIN32_FIND_DATAW,
    fileName: String,
): DirEntry? {
    val resolverPath: ResolverPath
    val needRootAccess: Boolean
    if (fileName != "..") {
        val path = VirtualPath.create(fileName).getOrElse { return null }
        resolverPath = ResolverPath.RelativePath(rootdir, path)
        needRootAccess = false
    } else {
        val newPath: WindowsRealPath = rootdirPath.parent ?: rootdirPath
        resolverPath = windowsDosPathNameToNtPathName(newPath.kString)
            .mapLeft { error: ResolvePathError -> AccessDenied("Can not resolve path: $error") }
            .map { ResolverPath.AbsoluteNtPath(it) }
            .bind()
        needRootAccess = true // TODO: remove
    }

    val fileInfo = useFileForAttributeAccess(
        path = resolverPath,
        withRootAccess = needRootAccess,
        followSymlinks = false,
        errorMapper = { it.toReadDirError() },
    ) { fileHandle -> fileHandle.getFileIdInfo().mapLeft(StatError::toReadDirError) }.bind()

    val filetype = Filetype.fromAttributes(FileAttributes(data.dwFileAttributes), ReparseTag(data.dwReserved0))

    return DirEntry(fileName, filetype, fileInfo.get64bitInode(), 0)
}
