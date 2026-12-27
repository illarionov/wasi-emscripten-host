/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.fdrights.FdRightsBlock
import at.released.weh.filesystem.fdrights.getChildDirectoryRights
import at.released.weh.filesystem.fdrights.getChildFileRights
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.internal.op.checkOpenFlags
import at.released.weh.filesystem.linux.fdresource.LinuxFileFdResource.NativeFileChannel
import at.released.weh.filesystem.linux.fdresource.LinuxFileSystemState
import at.released.weh.filesystem.linux.native.FileDirectoryFd
import at.released.weh.filesystem.linux.native.FileDirectoryFd.Directory
import at.released.weh.filesystem.linux.native.FileDirectoryFd.File
import at.released.weh.filesystem.linux.native.linuxOpenFileOrDirectory
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.path.virtual.VirtualPath.Companion.isDirectoryRequest
import at.released.weh.filesystem.posix.fdresource.PosixDirectoryChannel

internal class LinuxOpen(
    private val fsState: LinuxFileSystemState,
) : FileSystemOperationHandler<Open, OpenError, FileDescriptor> {
    override fun invoke(input: Open): Either<OpenError, FileDescriptor> {
        checkOpenFlags(input.openFlags, input.rights, input.path.isDirectoryRequest()).onLeft { return it.left() }

        return fsState.pathResolver.withOpenPath(input.path, input.baseDirectory) { base, path, resolveFlags ->
            linuxOpenFileOrDirectory(
                baseDirectoryFd = base.nativeFd,
                path = path,
                flags = input.openFlags,
                fdFlags = input.fdFlags,
                mode = input.mode,
                resolveFlags = resolveFlags,
            ).flatMap { opened -> register(opened, base.rights, input) }
        }
    }

    private fun register(
        opened: FileDirectoryFd,
        baseRights: FdRightsBlock,
        input: Open,
    ): Either<OpenError, FileDescriptor> = when (opened) {
        is File -> fsState.addFile(
            NativeFileChannel(
                fd = opened.fd,
                cachedType = opened.type,
                isInAppendMode = opened.isInAppendMode,
                rights = baseRights.getChildFileRights(input.rights),
            ),
        )

        is Directory -> fsState.addDirectory(
            PosixDirectoryChannel(
                nativeFd = opened.fd,
                isPreopened = false,
                virtualPath = input.path,
                rights = baseRights.getChildDirectoryRights(input.rights),
            ),
        )
    }.map { (fd, _) -> fd }
}
