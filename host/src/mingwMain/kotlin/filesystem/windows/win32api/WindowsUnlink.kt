/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api

import arrow.core.Either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.DirectoryNotEmpty
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.UnlinkError
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.filesystem.windows.win32api.fileinfo.setFileDispositionInfo
import at.released.weh.filesystem.windows.win32api.fileinfo.setFileDispositionInfoEx
import platform.windows.ERROR_ACCESS_DENIED
import platform.windows.ERROR_DIRECTORY
import platform.windows.ERROR_DIR_NOT_EMPTY
import platform.windows.ERROR_FILE_NOT_FOUND
import platform.windows.ERROR_INVALID_HANDLE
import platform.windows.ERROR_INVALID_PARAMETER
import platform.windows.ERROR_NOT_EMPTY
import platform.windows.ERROR_NOT_SUPPORTED
import platform.windows.HANDLE

/** Deletes the open entry on close. The file system checks for children when deleting a directory. */
internal fun HANDLE.unlink(): Either<UnlinkError, Unit> {
    val result = setFileDispositionInfoEx(deleteFile = true)
    val code = result.leftOrNull()?.code?.toInt()
    return if (code == ERROR_INVALID_PARAMETER || code == ERROR_NOT_SUPPORTED) {
        // If FileDispositionInfoEx is unsupported, retry SetFileInformationByHandle with FileDispositionInfo.
        // It cannot ignore the read-only attribute, and clearing it would affect all hard links to the file.
        setFileDispositionInfo(deleteFile = true).mapLeft { it.toUnlinkError() }
    } else {
        result.mapLeft { it.toUnlinkError() }
    }
}

private fun Win32ErrorCode.toUnlinkError(): UnlinkError = when (this.code.toInt()) {
    ERROR_ACCESS_DENIED -> AccessDenied("Cannot delete entry, access denied")
    ERROR_FILE_NOT_FOUND -> NoEntry("Entry not found")
    ERROR_INVALID_PARAMETER -> InvalidArgument("Incorrect path")
    ERROR_INVALID_HANDLE -> BadFileDescriptor("Bad file handle")
    ERROR_NOT_EMPTY, ERROR_DIR_NOT_EMPTY -> DirectoryNotEmpty("Directory not empty")
    ERROR_DIRECTORY -> NotDirectory("Invalid directory name")
    else -> IoError("Cannot delete entry: $this")
}
