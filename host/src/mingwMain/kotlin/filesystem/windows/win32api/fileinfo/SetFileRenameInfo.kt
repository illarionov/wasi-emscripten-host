/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api.fileinfo

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.path.real.windows.WindowsRealPath
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.host.platform.windows.FILE_RENAME_INFO_EX
import at.released.weh.host.platform.windows.SetFileInformationByHandle
import kotlinx.cinterop.CValues
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.alignOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.utf16
import platform.windows.FILE_INFO_BY_HANDLE_CLASS
import platform.windows.HANDLE

private const val FILE_RENAME_REPLACE_IF_EXISTS = 0x01U
private const val FILE_RENAME_IGNORE_READONLY_ATTRIBUTE = 0x40U

internal fun HANDLE.setFileRenameInfo(
    newName: WindowsRealPath,
    replaceReadOnly: Boolean,
): Either<Win32ErrorCode, Unit> = memScoped {
    val nameBytes: CValues<UShortVar> = newName.kString.utf16
    val fullSize = sizeOf<FILE_RENAME_INFO_EX>() + nameBytes.size
    val renameBuffer = alloc(fullSize, alignOf<FILE_RENAME_INFO_EX>())

    val renameInfo = renameBuffer.reinterpret<FILE_RENAME_INFO_EX>().apply {
        RootDirectory = null
        FileNameLength = (nameBytes.size - 2).toUInt()
        nameBytes.place(FileName)
    }

    val infoClass = if (!replaceReadOnly) {
        renameInfo.ReplaceIfExists = 1U
        FILE_INFO_BY_HANDLE_CLASS.FileRenameInfo.value.toInt()
    } else {
        // Ignore the attribute for this rename only, including when the destination has other hard links.
        renameInfo.Flags = FILE_RENAME_REPLACE_IF_EXISTS or FILE_RENAME_IGNORE_READONLY_ATTRIBUTE
        FILE_INFO_BY_HANDLE_CLASS.FileRenameInfoEx
    }
    val result = SetFileInformationByHandle(
        this@setFileRenameInfo,
        infoClass,
        renameInfo.ptr,
        fullSize.toUInt(),
    )
    return if (result != 0) {
        Unit.right()
    } else {
        Win32ErrorCode.getLast().left()
    }
}
