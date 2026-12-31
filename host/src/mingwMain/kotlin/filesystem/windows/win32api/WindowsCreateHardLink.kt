/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api

import arrow.core.Either
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.CrossDeviceLink
import at.released.weh.filesystem.error.Exists
import at.released.weh.filesystem.error.HardlinkError
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.filesystem.windows.win32api.fileinfo.setFileLinkInfo
import platform.windows.ERROR_ACCESS_DENIED
import platform.windows.ERROR_ALREADY_EXISTS
import platform.windows.ERROR_DIRECTORY
import platform.windows.ERROR_FILE_EXISTS
import platform.windows.ERROR_FILE_NOT_FOUND
import platform.windows.ERROR_INVALID_HANDLE
import platform.windows.ERROR_INVALID_PARAMETER
import platform.windows.ERROR_NOT_SAME_DEVICE
import platform.windows.HANDLE

internal fun windowsCreateHardLink(
    source: HANDLE,
    destination: NtPath.Relative,
): Either<HardlinkError, Unit> = source.setFileLinkInfo(destination).mapLeft { it.toHardLinkError() }

private fun Win32ErrorCode.toHardLinkError(): HardlinkError = when (this.code.toInt()) {
    ERROR_ACCESS_DENIED -> AccessDenied("Cannot create hard link, access denied")
    ERROR_NOT_SAME_DEVICE -> CrossDeviceLink("Hard links cannot cross volumes")
    ERROR_ALREADY_EXISTS, ERROR_FILE_EXISTS -> Exists("Cannot create a file when that file already exists")
    ERROR_DIRECTORY -> NotDirectory("Invalid directory name")
    ERROR_FILE_NOT_FOUND -> NotDirectory("Directory not found")
    ERROR_INVALID_HANDLE -> BadFileDescriptor("Bad file handle")
    ERROR_INVALID_PARAMETER -> InvalidArgument("Incorrect directory path")
    else -> InvalidArgument("Other error `$this`")
}
