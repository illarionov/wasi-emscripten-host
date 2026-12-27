/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux

import arrow.core.Either
import at.released.weh.filesystem.error.ReadLinkError
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.linux.fdresource.LinuxPathResolver
import at.released.weh.filesystem.linux.native.linuxReadLink
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.posix.PosixRealPath.PosixPathConverter
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.path.virtual.VirtualPath

internal class LinuxReadLink(
    private val pathResolver: LinuxPathResolver,
) : FileSystemOperationHandler<ReadLink, ReadLinkError, VirtualPath> {
    override fun invoke(input: ReadLink): Either<ReadLinkError, VirtualPath> =
        pathResolver.withPath(
            input.path,
            input.baseDirectory,
            false,
            ResolvePathError::toResolveRelativePathErrors,
            onPath = { base, path, _ -> linuxReadLink(base, path) },
            onResolvedFd = ::linuxReadLink,
        ).map(PosixPathConverter::toVirtualPath)
}
