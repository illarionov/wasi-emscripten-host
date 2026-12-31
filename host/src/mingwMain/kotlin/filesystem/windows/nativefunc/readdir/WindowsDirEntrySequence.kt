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
import at.released.weh.filesystem.internal.op.readdir.readEntry
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.windows.win32api.close
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.createfile.windowsNtOpenDirectory
import at.released.weh.filesystem.windows.win32api.fileinfo.WindowsDirectoryReader
import kotlinx.io.IOException
import platform.windows.HANDLE

/** Opens an independent enumeration cursor on the directory referenced by [rootHandle]. */
internal fun windowsReadDir(
    rootHandle: HANDLE,
    directoryParent: DirectoryParent,
): Either<ReadDirError, DirEntrySequence> = windowsNtOpenDirectory(NtPath.Relative(rootHandle))
    .mapLeft { it.toReadDirError() }
    .map { WindowsDirEntrySequence(it, directoryParent) }

/** Owns the enumeration handle until the listing ends, fails or is closed early. */
private class WindowsDirEntrySequence(
    private val handle: HANDLE,
    private val directoryParent: DirectoryParent,
) : DirEntrySequence {
    private val reader = WindowsDirectoryReader(handle)
    private var closed = false
    private var started = false

    override fun iterator(): Iterator<DirEntry> {
        check(!started) { "Iterator should be used only once" }
        started = true
        return object : AbstractIterator<DirEntry>() {
            override fun computeNext() {
                check(!closed) { "Stream is closed" }
                val entry = reader.readNext().getOrElse { throw IOException(it.message) }
                if (entry != null) {
                    setNext(directoryParent.readEntry(entry.name, entry.cookie) { entry })
                } else {
                    done()
                }
            }
        }
    }

    override fun close() {
        if (!closed) {
            closed = true
            handle.close().getOrElse { throw IOException(it.message) }
        }
    }

    override fun toString(): String = "WindowsDirEntrySequence($handle, closed=$closed)"
}

private fun FileSystemOperationError.toReadDirError(): ReadDirError = if (this is ReadDirError) {
    this
} else {
    IoError(message)
}
