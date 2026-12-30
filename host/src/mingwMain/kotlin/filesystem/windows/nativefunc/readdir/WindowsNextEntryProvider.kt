/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.nativefunc.readdir

import arrow.core.getOrElse
import at.released.weh.filesystem.internal.op.readdir.DirectoryParent
import at.released.weh.filesystem.path.real.windows.WindowsRealPath
import at.released.weh.filesystem.path.real.windows.normalizeWindowsPath
import at.released.weh.filesystem.posix.readdir.ReadDirResult
import at.released.weh.filesystem.posix.readdir.ReadDirResult.Companion.readDirResult
import at.released.weh.filesystem.windows.win32api.close
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.createfile.windowsNtOpenDirectory
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.filesystem.windows.win32api.filepath.getFinalPath
import kotlinx.cinterop.alloc
import kotlinx.cinterop.free
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import platform.windows.ERROR_NO_MORE_FILES
import platform.windows.FindClose
import platform.windows.FindFirstFileExW
import platform.windows.FindNextFileW
import platform.windows.HANDLE
import platform.windows.INVALID_HANDLE_VALUE
import platform.windows.WIN32_FIND_DATAW
import platform.windows._FINDEX_INFO_LEVELS.FindExInfoBasic
import platform.windows._FINDEX_SEARCH_OPS.FindExSearchNameMatch

internal interface WindowsNextEntryProvider : AutoCloseable {
    fun readNextDir(): ReadDirResult

    companion object {
        @Suppress("ReturnCount")
        fun create(
            rootHandle: HANDLE,
            directoryParent: DirectoryParent,
        ): FirstFileResult {
            val dirHandle: HANDLE = windowsNtOpenDirectory(NtPath.Relative(rootHandle)).getOrElse { openError ->
                val readDirError = openError.toReadDirError()
                return FirstFileResult.error(readDirError)
            }

            val rootPath = dirHandle.getFinalPath().getOrElse { getFinalPathError ->
                dirHandle.close().onLeft { /* ignore error */ }
                val readDirError = getFinalPathError.toReadDirError()
                return FirstFileResult.error(readDirError)
            }

            val childPattern = buildPathSearchPattern(rootPath, "*")

            return memScoped {
                val firstItemData: WIN32_FIND_DATAW = alloc()

                val searchHandle: HANDLE = FindFirstFileExW(
                    lpFileName = childPattern,
                    fInfoLevelId = FindExInfoBasic,
                    lpFindFileData = firstItemData.ptr,
                    fSearchOp = FindExSearchNameMatch,
                    lpSearchFilter = null,
                    dwAdditionalFlags = 0U,
                ) ?: INVALID_HANDLE_VALUE!!
                if (searchHandle == INVALID_HANDLE_VALUE) {
                    val error = Win32ErrorCode.getLast().toReadDirError()
                    dirHandle.close().onLeft { /* ignore error */ }
                    return FirstFileResult.error(error)
                }

                val provider = RealWindowsNextFileProvider(dirHandle, rootPath, searchHandle, directoryParent)
                val first = provider.readEntry(firstItemData) ?: provider.readNextDir()
                FirstFileResult(first, provider)
            }
        }

        private fun buildPathSearchPattern(root: WindowsRealPath, child: String): String {
            val pathString = "${root.kString}\\$child"
            return normalizeWindowsPath(pathString).getOrElse { pathString }
        }
    }
}

private class RealWindowsNextFileProvider(
    private val directoryHandle: HANDLE,
    private val rootAbsolutePath: WindowsRealPath,
    private val searchHandle: HANDLE,
    private val directoryParent: DirectoryParent,
) : WindowsNextEntryProvider {
    private var isClosed: Boolean = false
    private val findData: WIN32_FIND_DATAW = nativeHeap.alloc()

    override fun readNextDir(): ReadDirResult {
        check(!isClosed)

        while (FindNextFileW(searchHandle, findData.ptr) != 0) {
            readEntry(findData)?.let { return it }
        }

        val lastError = Win32ErrorCode.getLast()
        close()
        return if (lastError.code == ERROR_NO_MORE_FILES.toUInt()) {
            ReadDirResult.EndOfStream
        } else {
            ReadDirResult.Error(lastError.toReadDirError())
        }
    }

    fun readEntry(data: WIN32_FIND_DATAW): ReadDirResult? {
        val entry = readDirEntry(directoryHandle, rootAbsolutePath, data, directoryParent).getOrElse {
            close()
            return it.readDirResult()
        }
        return entry?.readDirResult()
    }

    override fun close() {
        if (!isClosed) {
            isClosed = true
            nativeHeap.free(findData.ptr)
            FindClose(searchHandle)
            directoryHandle.close().onLeft { /* ignore error */ }
        }
    }
}

internal object ClosedNextDirProvider : WindowsNextEntryProvider {
    override fun readNextDir(): ReadDirResult {
        error("Provider Closed")
    }

    override fun close() = Unit
}
