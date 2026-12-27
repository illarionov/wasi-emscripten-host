/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux

import arrow.core.Either
import at.released.weh.filesystem.error.ChownError
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.linux.fdresource.LinuxPathResolver
import at.released.weh.filesystem.linux.native.linuxChown
import at.released.weh.filesystem.op.chown.Chown
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.toResolveRelativePathErrors

internal class LinuxChown(
    private val pathResolver: LinuxPathResolver,
) : FileSystemOperationHandler<Chown, ChownError, Unit> {
    override fun invoke(input: Chown): Either<ChownError, Unit> =
        pathResolver.withPath(
            input.path,
            input.baseDirectory,
            input.followSymlinks,
            ResolvePathError::toResolveRelativePathErrors,
            onPath = { base, path, nativeFollowSymlinks ->
                linuxChown(base, path, input.owner, input.group, nativeFollowSymlinks)
            },
            onResolvedFd = { fd -> linuxChown(fd, input.owner, input.group) },
        )
}
