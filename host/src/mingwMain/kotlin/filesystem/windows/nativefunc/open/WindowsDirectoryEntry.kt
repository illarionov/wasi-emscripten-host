/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.nativefunc.open

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.ResolveRelativePathErrors
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.path.withPathErrorAsCommonError
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError
import at.released.weh.filesystem.windows.path.ResolverPath
import at.released.weh.filesystem.windows.win32api.close
import platform.windows.FILE_ATTRIBUTE_DIRECTORY
import platform.windows.FILE_DIRECTORY_FILE
import platform.windows.FILE_READ_ATTRIBUTES
import platform.windows.FILE_TRAVERSE
import platform.windows.HANDLE

/**
 * Resolves the dirname of a restricted path and lends its handle and the unexpanded basename to [block].
 * Direct children reuse the base handle. The caller must not follow the final entry.
 */
internal fun <R> ResolverPath.RelativePath.withDirectoryEntry(
    block: (parent: HANDLE, basename: String) -> Either<ResolveRelativePathErrors, R>,
): Either<ResolveRelativePathErrors, R> = either {
    val name = path.toString().trimEnd('/')
    val basename = name.substringAfterLast('/')
    when (basename) {
        "", "." -> raise(InvalidArgument("Expected a directory entry name"))
        ".." -> raise(NotCapable("Cannot use the parent directory as an entry name"))
    }

    val dirname = name.substringBeforeLast('/', missingDelimiterValue = ".")
    if (dirname == ".") {
        return block(handle, basename)
    }

    val parent = WindowsSymlinkResolver(
        base = handle,
        path = VirtualPath.create(dirname).withPathErrorAsCommonError().bind(),
        desiredAccess = FILE_TRAVERSE or FILE_READ_ATTRIBUTES,
        fileAttributes = FILE_ATTRIBUTE_DIRECTORY,
        createOptions = FILE_DIRECTORY_FILE,
    ).resolve().withResolvePathErrorAsCommonError().bind()
    try {
        block(parent, basename).bind()
    } finally {
        parent.close()
    }
}
