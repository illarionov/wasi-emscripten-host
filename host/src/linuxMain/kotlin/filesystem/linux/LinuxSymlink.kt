/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux

import arrow.core.Either
import arrow.core.flatMap
import at.released.weh.filesystem.error.SymlinkError
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.linux.fdresource.LinuxPathResolver
import at.released.weh.filesystem.linux.native.linuxSymlink
import at.released.weh.filesystem.op.symlink.Symlink
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.posix.PosixRealPath.PosixPathConverter
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.posix.validateSymlinkTarget

internal class LinuxSymlink(
    private val pathResolver: LinuxPathResolver,
) : FileSystemOperationHandler<Symlink, SymlinkError, Unit> {
    override fun invoke(input: Symlink): Either<SymlinkError, Unit> {
        return validateSymlinkTarget(input.oldPath, input.allowAbsoluteOldPath)
            .flatMap {
                val oldRealPath = PosixPathConverter.toRealPath(input.oldPath)
                pathResolver.withDirectoryEntry(
                    input.newPath,
                    input.newPathBaseDirectory,
                    ResolvePathError::toResolveRelativePathErrors,
                ) { base, path ->
                    linuxSymlink(oldRealPath, path, base)
                }
            }
    }
}
