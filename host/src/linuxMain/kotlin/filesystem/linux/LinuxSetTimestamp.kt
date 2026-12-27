/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux

import arrow.core.Either
import at.released.weh.filesystem.error.SetTimestampError
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.linux.fdresource.LinuxPathResolver
import at.released.weh.filesystem.linux.native.linuxSetTimestamp
import at.released.weh.filesystem.op.settimestamp.SetTimestamp
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.toResolveRelativePathErrors

internal class LinuxSetTimestamp(
    private val pathResolver: LinuxPathResolver,
) : FileSystemOperationHandler<SetTimestamp, SetTimestampError, Unit> {
    override fun invoke(input: SetTimestamp): Either<SetTimestampError, Unit> =
        pathResolver.withPath(
            input.path,
            input.baseDirectory,
            input.followSymlinks,
            ResolvePathError::toResolveRelativePathErrors,
            onPath = { base, path, nativeFollowSymlinks ->
                linuxSetTimestamp(base, path, input.atimeNanoseconds, input.mtimeNanoseconds, nativeFollowSymlinks)
            },
            onResolvedFd = { fd -> linuxSetTimestamp(fd, input.atimeNanoseconds, input.mtimeNanoseconds) },
        )
}
