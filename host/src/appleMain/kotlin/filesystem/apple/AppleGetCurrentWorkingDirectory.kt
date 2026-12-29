/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.apple

import arrow.core.Either
import at.released.weh.filesystem.error.GetCurrentWorkingDirectoryError
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.model.BaseDirectory.CurrentWorkingDirectory
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.toGetCwdError
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.posix.fdresource.PosixBaseDirectoryResolver
import at.released.weh.filesystem.posix.fdresource.PosixDirectoryChannel

internal class AppleGetCurrentWorkingDirectory(
    private val baseDirectoryResolver: PosixBaseDirectoryResolver,
) : FileSystemOperationHandler<Unit, GetCurrentWorkingDirectoryError, VirtualPath> {
    override fun invoke(input: Unit): Either<GetCurrentWorkingDirectoryError, VirtualPath> {
        return baseDirectoryResolver.getBaseDirectory(CurrentWorkingDirectory)
            .mapLeft<GetCurrentWorkingDirectoryError>(ResolvePathError::toGetCwdError)
            .map { cwdFd: PosixDirectoryChannel -> cwdFd.workingDirectoryPath }
    }
}
