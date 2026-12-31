/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.SymlinkError
import at.released.weh.filesystem.path.real.windows.WindowsPathType.RELATIVE
import at.released.weh.filesystem.path.real.windows.WindowsRealPath
import at.released.weh.filesystem.path.withResolvePathErrorAsCommonError
import at.released.weh.filesystem.windows.toNtPath
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.createfile.toOpenError
import at.released.weh.filesystem.windows.win32api.createfile.windowsNtCreateFile
import at.released.weh.filesystem.windows.win32api.deviceiocontrol.setSymlinkReparsePoint
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.filesystem.windows.win32api.fileinfo.setFileDispositionInfo
import platform.windows.DELETE
import platform.windows.ERROR_ACCESS_DENIED
import platform.windows.ERROR_FILENAME_EXCED_RANGE
import platform.windows.ERROR_INVALID_PARAMETER
import platform.windows.ERROR_PRIVILEGE_NOT_HELD
import platform.windows.FILE_ATTRIBUTE_DIRECTORY
import platform.windows.FILE_ATTRIBUTE_NORMAL
import platform.windows.FILE_CREATE
import platform.windows.FILE_DIRECTORY_FILE
import platform.windows.FILE_GENERIC_WRITE
import platform.windows.FILE_NON_DIRECTORY_FILE
import platform.windows.FILE_OPEN_REPARSE_POINT
import platform.windows.FILE_SYNCHRONOUS_IO_NONALERT

/** Creates the link relative to the resolved parent and sets its target on the same handle. */
internal fun windowsCreateSymbolicLink(
    target: WindowsRealPath,
    destination: NtPath.Relative,
    type: SymlinkType,
): Either<SymlinkError, Unit> = either {
    val substituteName = if (target.type == RELATIVE) {
        target.kString
    } else {
        target.toNtPath().withResolvePathErrorAsCommonError().bind().kString
    }
    val directory = type == SymlinkType.SYMLINK_TO_DIRECTORY
    val options = if (directory) FILE_DIRECTORY_FILE else FILE_NON_DIRECTORY_FILE
    val handle = windowsNtCreateFile(
        ntPath = destination,
        desiredAccess = FILE_GENERIC_WRITE or DELETE,
        fileAttributes = if (directory) FILE_ATTRIBUTE_DIRECTORY else FILE_ATTRIBUTE_NORMAL,
        shareAccess = 0,
        createDisposition = FILE_CREATE,
        createOptions = options or FILE_OPEN_REPARSE_POINT or FILE_SYNCHRONOUS_IO_NONALERT,
    ).mapLeft { result ->
        val error = result.toOpenError()
        if (error is SymlinkError) error else IoError(error.message)
    }.bind()

    try {
        handle.setSymlinkReparsePoint(target, substituteName).mapLeft { code ->
            // FILE_CREATE guarantees that cleanup cannot remove a pre-existing entry.
            val cleanupError = handle.setFileDispositionInfo(deleteFile = true).leftOrNull()
            if (cleanupError == null) {
                code.toSymlinkError()
            } else {
                IoError("Cannot set symlink target ($code) or remove the new entry ($cleanupError)")
            }
        }.bind()
    } finally {
        handle.close()
    }
}

private fun Win32ErrorCode.toSymlinkError(): SymlinkError = when (code.toInt()) {
    ERROR_ACCESS_DENIED -> AccessDenied("Cannot create symlink, access denied")
    ERROR_FILENAME_EXCED_RANGE -> NameTooLong("Symlink target is too long")
    ERROR_INVALID_PARAMETER -> InvalidArgument("Incorrect path")
    ERROR_PRIVILEGE_NOT_HELD -> AccessDenied("Cannot create symlink, a required privilege is not held")
    else -> IoError("Cannot set symlink target: $this")
}

internal enum class SymlinkType {
    SYMLINK_TO_FILE,
    SYMLINK_TO_DIRECTORY,
}
