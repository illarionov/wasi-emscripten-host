/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.nativefunc.readdir

import arrow.core.Either
import arrow.core.getOrElse
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.ReadDirError
import at.released.weh.filesystem.internal.op.readdir.DirectoryParent
import at.released.weh.filesystem.internal.op.readdir.OffsetCookieDecorator
import at.released.weh.filesystem.internal.op.readdir.readEntry
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Start
import at.released.weh.filesystem.posix.readdir.PosixDirectoryIterator
import at.released.weh.filesystem.posix.readdir.ReadDirResult
import at.released.weh.filesystem.windows.win32api.close
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.createfile.windowsNtOpenDirectory
import at.released.weh.filesystem.windows.win32api.fileinfo.WindowsDirectoryReader
import platform.windows.HANDLE

/** Opens an independent enumeration cursor on the directory referenced by [rootHandle]. */
internal fun windowsReadDir(
    rootHandle: HANDLE,
    startPosition: DirSequenceStartPosition,
    directoryParent: DirectoryParent,
): Either<ReadDirError, DirEntrySequence> = windowsNtOpenDirectory(NtPath.Relative(rootHandle))
    .mapLeft { it.toReadDirError() }
    .map { WindowsDirEntrySequence(it, startPosition, directoryParent) }

/** Owns the enumeration handle until the listing ends, fails or is closed early. */
private class WindowsDirEntrySequence(
    private val handle: HANDLE,
    private val startPosition: DirSequenceStartPosition,
    private val directoryParent: DirectoryParent,
) : DirEntrySequence {
    private var isClosed = false
    private var started = false
    private var reader: WindowsDirectoryReader? = WindowsDirectoryReader(handle)

    override fun iterator(): Iterator<DirEntry> {
        check(!isClosed) { "Stream is closed" }
        check(!started) { "Iterator should be used only once" }
        started = true

        val iterator = PosixDirectoryIterator(readNext(), ::isClosed, ::readNext)
        val cookie = when (startPosition) {
            Start -> 0
            is Cookie -> startPosition.cookie
        }
        return OffsetCookieDecorator(iterator, cookie)
    }

    private fun readNext(): ReadDirResult {
        val entry = checkNotNull(reader).readNext().getOrElse {
            releaseHandle()
            return ReadDirResult.Error(it.toReadDirError())
        }
        return if (entry != null) {
            ReadDirResult.Entry(directoryParent.readEntry(entry.name, entry.cookie) { entry })
        } else {
            releaseHandle()
            ReadDirResult.EndOfStream
        }
    }

    override fun close() {
        isClosed = true
        releaseHandle()
    }

    private fun releaseHandle() {
        if (reader != null) {
            reader = null
            handle.close().onLeft { /* ignore error */ }
        }
    }

    override fun toString(): String {
        return "WindowsDirEntrySequence($handle, $startPosition, isClosed=$isClosed)"
    }
}

private fun FileSystemOperationError.toReadDirError(): ReadDirError = if (this is ReadDirError) {
    this
} else {
    IoError(message)
}
