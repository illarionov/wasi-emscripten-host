/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api.deviceiocontrol

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.path.real.windows.WindowsPathType.RELATIVE
import at.released.weh.filesystem.path.real.windows.WindowsRealPath
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.host.platform.windows.REPARSE_DATA_BUFFER
import at.released.weh.host.platform.windows.REPARSE_DATA_BUFFER_SYMLINK_PATH_BUFFER_OFFSET
import kotlinx.cinterop.alignOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.utf16
import platform.windows.DWORDVar
import platform.windows.DeviceIoControl
import platform.windows.ERROR_FILENAME_EXCED_RANGE
import platform.windows.FSCTL_SET_REPARSE_POINT
import platform.windows.HANDLE
import platform.windows.IO_REPARSE_TAG_SYMLINK
import platform.windows.MAXIMUM_REPARSE_DATA_BUFFER_SIZE
import platform.windows.SYMLINK_FLAG_RELATIVE

private const val REPARSE_HEADER_SIZE = 8

/** Stores both the NT target and the name displayed to the user, with offsets counted in bytes. */
internal fun HANDLE.setSymlinkReparsePoint(
    target: WindowsRealPath,
    substituteName: String,
): Either<Win32ErrorCode, Unit> = memScoped {
    val printName = target.kString
    // Both UTF-16 strings include a terminator, excluded from their individual length fields.
    val size = REPARSE_DATA_BUFFER_SYMLINK_PATH_BUFFER_OFFSET +
            (substituteName.length.toLong() + printName.length + 2) * Char.SIZE_BYTES
    if (size > MAXIMUM_REPARSE_DATA_BUFFER_SIZE) {
        return Win32ErrorCode(ERROR_FILENAME_EXCED_RANGE.toUInt()).left()
    }
    val data = alloc(size, alignOf<REPARSE_DATA_BUFFER>()).reinterpret<REPARSE_DATA_BUFFER>()
    data.ReparseTag = IO_REPARSE_TAG_SYMLINK
    data.ReparseDataLength = (size - REPARSE_HEADER_SIZE).toUShort()
    data.Reserved = 0U
    with(data.SymbolicLinkReparseBuffer) {
        SubstituteNameOffset = 0U
        SubstituteNameLength = (substituteName.length * Char.SIZE_BYTES).toUShort()
        PrintNameOffset = ((substituteName.length + 1) * Char.SIZE_BYTES).toUShort()
        PrintNameLength = (printName.length * Char.SIZE_BYTES).toUShort()
        Flags = if (target.type == RELATIVE) SYMLINK_FLAG_RELATIVE.toUInt() else 0U
        "$substituteName\u0000$printName".utf16.place(PathBuffer)
    }

    val bytesReturned: DWORDVar = alloc()
    val result = DeviceIoControl(
        hDevice = this@setSymlinkReparsePoint,
        dwIoControlCode = FSCTL_SET_REPARSE_POINT.toUInt(),
        lpInBuffer = data.ptr,
        nInBufferSize = size.toUInt(),
        lpOutBuffer = null,
        nOutBufferSize = 0U,
        lpBytesReturned = bytesReturned.ptr,
        lpOverlapped = null,
    )
    if (result != 0) Unit.right() else Win32ErrorCode.getLast().left()
}
