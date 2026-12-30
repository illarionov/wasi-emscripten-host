/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import arrow.core.flatMap
import at.released.weh.filesystem.error.ReadLinkError
import at.released.weh.filesystem.fdresource.nio.readSymbolicLinkTarget
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError

internal class NioReadLink(
    private val fsState: NioFileSystemState,
) : FileSystemOperationHandler<ReadLink, ReadLinkError, VirtualPath> {
    override fun invoke(input: ReadLink): Either<ReadLinkError, VirtualPath> =
        fsState.pathResolver.resolve(input.path, input.baseDirectory, followSymlinks = false)
            .withResolvePathErrorAsCommonError()
            .flatMap { path -> readSymbolicLinkTarget(path.nio) }
}
