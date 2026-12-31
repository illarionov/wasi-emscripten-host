/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api.fileinfo

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.StatError
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.filesystem.windows.win32api.ext.asByteString
import at.released.weh.filesystem.windows.win32api.ext.fromAttributes
import at.released.weh.filesystem.windows.win32api.ext.get64BitInodeFromFileId
import at.released.weh.filesystem.windows.win32api.ext.readChars
import at.released.weh.filesystem.windows.win32api.model.FileAttributes
import at.released.weh.filesystem.windows.win32api.model.ReparseTag
import at.released.weh.host.platform.windows.FILE_ID_EXTD_DIR_INFO
import at.released.weh.host.platform.windows.GetFileInformationByHandleEx
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CStructVar
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.windows.ERROR_INVALID_FUNCTION
import platform.windows.ERROR_INVALID_PARAMETER
import platform.windows.ERROR_NOT_SUPPORTED
import platform.windows.ERROR_NO_MORE_FILES
import platform.windows.FILE_ID_BOTH_DIR_INFO
import platform.windows.HANDLE
import platform.windows._FILE_INFO_BY_HANDLE_CLASS
import platform.windows._FILE_INFO_BY_HANDLE_CLASS.FileIdBothDirectoryInfo
import platform.windows._FILE_INFO_BY_HANDLE_CLASS.FileIdBothDirectoryRestartInfo

private const val DIRECTORY_BUFFER_SIZE = 16 * 1024
private const val DIRECTORY_PROBE_BUFFER_SIZE = 4096

/**
 * Reads batches of directory entries from [handle]. The caller owns the handle and its enumeration cursor.
 * Each entry includes the file ID and reparse tag, so no child needs to be opened.
 */
internal class WindowsDirectoryReader(
    private val handle: HANDLE,
    private val bufferSize: Int = DIRECTORY_BUFFER_SIZE,
    private var extended: Boolean = true,
) {
    init {
        require(bufferSize >= sizeOf<FILE_ID_BOTH_DIR_INFO>() && bufferSize % Long.SIZE_BYTES == 0)
    }

    // Both Windows record formats require 8-byte alignment.
    private val buffer = LongArray(bufferSize / Long.SIZE_BYTES)
    private var offset = 0
    private var restart = true

    /** Returns null when Windows reports the end of the directory. */
    fun readNext(): Either<StatError, DirEntry?> = either {
        buffer.usePinned { pinned ->
            if (offset == 0 && !readBatch(pinned.addressOf(0))) {
                return@either null
            }
            val record = pinned.addressOf(offset / Long.SIZE_BYTES)
            if (extended) {
                readExtendedEntry(record.reinterpret<FILE_ID_EXTD_DIR_INFO>().pointed)
            } else {
                readBasicEntry(record.reinterpret<FILE_ID_BOTH_DIR_INFO>().pointed)
            }
        }
    }

    private fun Raise<StatError>.readBatch(address: CPointer<LongVar>): Boolean {
        var error = queryDirectory(address)
        // Some file systems only support 64-bit IDs. Never restart a partially consumed listing.
        if (restart && extended && error?.isUnsupportedInfoClass() == true) {
            extended = false
            error = queryDirectory(address)
        }
        restart = false
        return when {
            error == null -> true
            error.code.toInt() == ERROR_NO_MORE_FILES -> false
            else -> raise(error.getFileInfoErrorToStatError())
        }
    }

    private fun queryDirectory(address: CPointer<LongVar>): Win32ErrorCode? {
        val infoClass = when {
            extended && restart -> _FILE_INFO_BY_HANDLE_CLASS.FileIdExtdDirectoryRestartInfo
            extended -> _FILE_INFO_BY_HANDLE_CLASS.FileIdExtdDirectoryInfo
            restart -> FileIdBothDirectoryRestartInfo.value.toInt()
            else -> FileIdBothDirectoryInfo.value.toInt()
        }
        val result = GetFileInformationByHandleEx(handle, infoClass, address, bufferSize.toUInt())
        return if (result != 0) null else Win32ErrorCode.getLast()
    }

    private fun Raise<StatError>.readExtendedEntry(entry: FILE_ID_EXTD_DIR_INFO): DirEntry {
        return DirEntry(
            name = readNameAndAdvance(entry, entry.FileName, entry.FileNameLength, entry.NextEntryOffset),
            type = Filetype.fromAttributes(FileAttributes(entry.FileAttributes), ReparseTag(entry.ReparsePointTag)),
            inode = get64BitInodeFromFileId(entry.FileId.asByteString()),
            cookie = 0,
        )
    }

    private fun Raise<StatError>.readBasicEntry(entry: FILE_ID_BOTH_DIR_INFO): DirEntry {
        return DirEntry(
            name = readNameAndAdvance(entry, entry.FileName, entry.FileNameLength, entry.NextEntryOffset),
            // For reparse points FILE_ID_BOTH_DIR_INFO carries the tag in EaSize.
            type = Filetype.fromAttributes(FileAttributes(entry.FileAttributes), ReparseTag(entry.EaSize)),
            inode = entry.FileId.QuadPart,
            cookie = 0,
        )
    }

    /** Reads the non-null-terminated UTF-16 name and advances to the next record in this batch. */
    private fun Raise<StatError>.readNameAndAdvance(
        record: CStructVar,
        name: CPointer<UShortVar>,
        nameBytes: UInt,
        next: UInt,
    ): String {
        // sizeof includes the first WCHAR and trailing padding, so use the field's actual offset.
        val nameOffset = (name.rawValue.toLong() - record.rawPtr.toLong()).toInt()
        val remaining = bufferSize - offset
        val recordSize = if (next == 0U) remaining else next.toInt()
        ensure(recordSize in nameOffset..remaining && recordSize % Long.SIZE_BYTES == 0) {
            IoError("Invalid directory entry offset")
        }
        val length = nameBytes.toInt()
        ensure(length in 1..(recordSize - nameOffset) && length % Char.SIZE_BYTES == 0) {
            IoError("Invalid directory entry name length")
        }
        // NextEntryOffset is relative to this record. Zero ends the batch, not the directory.
        offset = if (next == 0U) 0 else offset + recordSize
        ensure(bufferSize - offset >= nameOffset) { IoError("Truncated directory entry") }
        return name.readChars(length / Char.SIZE_BYTES).concatToString()
    }
}

private fun Win32ErrorCode.isUnsupportedInfoClass(): Boolean = when (code.toInt()) {
    ERROR_INVALID_FUNCTION, ERROR_INVALID_PARAMETER, ERROR_NOT_SUPPORTED -> true
    else -> false
}

/** Checks a freshly opened directory, stopping at the first entry other than "." or "..". */
internal fun HANDLE.isDirectoryEmpty(): Either<StatError, Boolean> = either {
    val reader = WindowsDirectoryReader(this@isDirectoryEmpty, DIRECTORY_PROBE_BUFFER_SIZE, extended = false)
    var entry = reader.readNext().bind()
    while (entry != null) {
        if (entry.name != "." && entry.name != "..") {
            return@either false
        }
        entry = reader.readNext().bind()
    }
    true
}
