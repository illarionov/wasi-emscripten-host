/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.nativefunc.open

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.ResolveRelativePathErrors
import at.released.weh.filesystem.path.real.windows.nt.WindowsNtObjectManagerPath
import at.released.weh.filesystem.path.real.windows.nt.WindowsNtRelativePath
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.path.withPathErrorAsCommonError
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError
import at.released.weh.filesystem.windows.path.ResolverPath
import at.released.weh.filesystem.windows.win32api.close
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.createfile.windowsNtOpenDirectory
import platform.windows.FILE_ATTRIBUTE_DIRECTORY
import platform.windows.FILE_DIRECTORY_FILE
import platform.windows.FILE_READ_ATTRIBUTES
import platform.windows.FILE_TRAVERSE

/**
 * Resolves the dirname of a restricted path and lends its handle and the unexpanded basename to [block].
 * Direct children reuse the base handle. The caller must not follow the final entry.
 */
internal fun <R> ResolverPath.RelativePath.withDirectoryEntry(
    block: (NtPath.Relative) -> R,
): Either<ResolveRelativePathErrors, R> = either {
    val name = path.toString().trimEnd('/')
    val basename = name.substringAfterLast('/')
    when (basename) {
        "", "." -> raise(InvalidArgument("Expected a directory entry name"))
        ".." -> raise(NotCapable("Cannot use the parent directory as an entry name"))
    }

    if (':' in basename) {
        raise(InvalidArgument("Expected a file name without a drive or stream"))
    }
    val entry = WindowsNtRelativePath.create(basename).withPathErrorAsCommonError().bind()
    val dirname = name.substringBeforeLast('/', missingDelimiterValue = ".")
    if (dirname == ".") {
        return@either block(NtPath.Relative(handle, entry))
    }

    val parent = WindowsSymlinkResolver(
        base = handle,
        path = VirtualPath.create(dirname).withPathErrorAsCommonError().bind(),
        desiredAccess = FILE_TRAVERSE or FILE_READ_ATTRIBUTES,
        fileAttributes = FILE_ATTRIBUTE_DIRECTORY,
        createOptions = FILE_DIRECTORY_FILE,
    ).resolve().withResolvePathErrorAsCommonError().bind()
    try {
        block(NtPath.Relative(parent, entry))
    } finally {
        parent.close()
    }
}

/** The NT provider can follow intermediate links itself when the guest has root access. */
internal fun <R> NtPath.withUnrestrictedDirectoryEntry(
    block: (NtPath.Relative) -> R,
): Either<ResolveRelativePathErrors, R> = either {
    val name = pathString.trimEnd('\\')
    val basename = name.substringAfterLast('\\')
    if (basename.isEmpty()) {
        raise(InvalidArgument("Expected a directory entry name"))
    }

    val entry = WindowsNtRelativePath.create(basename).withPathErrorAsCommonError().bind()
    val dirname = name.dropLast(basename.length)
    val parentPath = when (this@withUnrestrictedDirectoryEntry) {
        is NtPath.Relative -> {
            if (dirname.isEmpty()) return@either block(NtPath.Relative(handle, entry))
            NtPath.Relative(handle, WindowsNtRelativePath.create(dirname).withPathErrorAsCommonError().bind())
        }

        is NtPath.Absolute -> NtPath.Absolute(
            WindowsNtObjectManagerPath.create(dirname).withPathErrorAsCommonError().bind(),
        )
    }
    val parent = windowsNtOpenDirectory(
        parentPath,
        desiredAccess = FILE_TRAVERSE or FILE_READ_ATTRIBUTES,
    )
        .mapLeft { it as? ResolveRelativePathErrors ?: IoError(it.message) }
        .bind()
    try {
        block(NtPath.Relative(parent, entry))
    } finally {
        parent.close()
    }
}
