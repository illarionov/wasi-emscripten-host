/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api.fileinfo

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.host.platform.windows.FILE_INFORMATION_CLASS
import at.released.weh.host.platform.windows.FILE_RENAME_INFO_EX
import at.released.weh.host.platform.windows.FileLinkInformation
import at.released.weh.host.platform.windows.FileRenameInformation
import at.released.weh.host.platform.windows.IO_STATUS_BLOCK
import at.released.weh.host.platform.windows.NtSetInformationFile
import at.released.weh.host.platform.windows.RtlNtStatusToDosError
import kotlinx.cinterop.alignOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.utf16
import platform.windows.HANDLE

// The MinGW winternl.h shipped with Kotlin/Native predates FileRenameInformationEx.
private const val FILE_RENAME_INFORMATION_EX = 65U
private const val FILE_RENAME_REPLACE_IF_EXISTS = 0x01U
private const val FILE_RENAME_IGNORE_READONLY_ATTRIBUTE = 0x40U

internal fun HANDLE.setFileRenameInfo(
    destination: NtPath.Relative,
    replaceReadOnly: Boolean,
): Either<Win32ErrorCode, Unit> {
    return if (replaceReadOnly) {
        // Ignore the attribute for this rename only, even if the destination has other hard links.
        setFileNameInformation(
            destination,
            FILE_RENAME_INFORMATION_EX,
            FILE_RENAME_REPLACE_IF_EXISTS or FILE_RENAME_IGNORE_READONLY_ATTRIBUTE,
        )
    } else {
        setFileNameInformation(destination, FileRenameInformation, FILE_RENAME_REPLACE_IF_EXISTS)
    }
}

/** Adds a new name for the open file without replacing an existing entry. */
internal fun HANDLE.setFileLinkInfo(destination: NtPath.Relative): Either<Win32ErrorCode, Unit> =
    setFileNameInformation(destination, FileLinkInformation, flags = 0U)

// FILE_LINK_INFORMATION and FILE_RENAME_INFORMATION have the same layout. For the legacy
// information classes only the first byte of Flags (ReplaceIfExists) is used.
private fun HANDLE.setFileNameInformation(
    destination: NtPath.Relative,
    infoClass: FILE_INFORMATION_CLASS,
    flags: UInt,
): Either<Win32ErrorCode, Unit> = memScoped {
    val name = destination.pathString.utf16
    val size = sizeOf<FILE_RENAME_INFO_EX>() + name.size
    val info = alloc(size, alignOf<FILE_RENAME_INFO_EX>()).reinterpret<FILE_RENAME_INFO_EX>().apply {
        Flags = flags
        RootDirectory = destination.handle
        FileNameLength = (name.size - Char.SIZE_BYTES).toUInt()
        name.place(FileName)
    }
    val ioStatus: IO_STATUS_BLOCK = alloc()
    val status = NtSetInformationFile(this@setFileNameInformation, ioStatus.ptr, info.ptr, size.toUInt(), infoClass)
    return if (status >= 0) {
        Unit.right()
    } else {
        Win32ErrorCode(RtlNtStatusToDosError(status)).left()
    }
}
