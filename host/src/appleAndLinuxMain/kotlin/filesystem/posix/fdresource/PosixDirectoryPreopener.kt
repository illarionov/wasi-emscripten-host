/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.fdresource

import arrow.core.Either
import at.released.weh.filesystem.error.CloseError
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.fdrights.FdRightsBlock
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FdflagsType
import at.released.weh.filesystem.model.FileMode
import at.released.weh.filesystem.op.opencreate.OpenFileFlag
import at.released.weh.filesystem.op.opencreate.OpenFileFlags
import at.released.weh.filesystem.op.opencreate.OpenFileFlagsType
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.path.real.posix.PosixRealPath.PosixPathConverter
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.NativeDirectoryFd.Companion.CURRENT_WORKING_DIRECTORY
import at.released.weh.filesystem.posix.nativefunc.posixClose
import at.released.weh.filesystem.preopened.BatchDirectoryOpener

internal class PosixDirectoryPreopener(
    private val posixOpen: PosixOpenCommand,
) : BatchDirectoryOpener<PosixRealPath, PosixDirectoryChannel>(
    pathFactory = PosixRealPath,
) {
    override fun preopenCurrentWorkingDirectory(path: PosixRealPath): Either<OpenError, PosixDirectoryChannel> =
        super.preopenCurrentWorkingDirectory(path).map { channel ->
            // Emscripten getcwd needs the configured path. WASI exposes this preopen as ".".
            channel.copy(workingDirectoryPath = PosixPathConverter.toVirtualPath(path))
        }

    override fun preopenDirectory(
        path: PosixRealPath,
        virtualPath: VirtualPath,
        baseDirectoryFd: PosixDirectoryChannel?,
    ): Either<OpenError, PosixDirectoryChannel> {
        val cwdFd = baseDirectoryFd?.nativeFd ?: CURRENT_WORKING_DIRECTORY
        return posixOpen(
            baseDirectoryFd = cwdFd,
            path = path,
            flags = OpenFileFlag.O_PATH or OpenFileFlag.O_DIRECTORY,
            fdFlags = 0,
            mode = 0,
        ).map { nativeFd: Int ->
            PosixDirectoryChannel(
                nativeFd = NativeDirectoryFd(nativeFd),
                isPreopened = true,
                virtualPath = virtualPath,
                rights = FdRightsBlock.DIRECTORY_BASE_RIGHTS_BLOCK,
            )
        }
    }

    override fun closeResource(resource: PosixDirectoryChannel): Either<CloseError, Unit> {
        return posixClose(resource.nativeFd)
    }

    internal fun interface PosixOpenCommand {
        operator fun invoke(
            baseDirectoryFd: NativeDirectoryFd,
            path: PosixRealPath,
            @OpenFileFlagsType flags: OpenFileFlags,
            @FdflagsType fdFlags: Fdflags,
            @FileMode mode: Int?,
        ): Either<OpenError, Int>
    }
}
