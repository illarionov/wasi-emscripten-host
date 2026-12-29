/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.readdir

import at.released.weh.filesystem.internal.op.readdir.DirectoryParent
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.path.virtual.VirtualPath
import kotlinx.atomicfu.AtomicBoolean
import kotlinx.atomicfu.atomic
import kotlinx.cinterop.CPointer
import kotlinx.io.IOException
import platform.posix.DIR
import platform.posix.closedir
import platform.posix.errno
import platform.posix.rewinddir
import platform.posix.seekdir
import platform.posix.strerror

internal class PosixDirEntrySequence(
    private val virtualPath: VirtualPath,
    private val dir: CPointer<DIR>,
    private val startPosition: DirSequenceStartPosition,
    private val directoryParent: DirectoryParent,
) : DirEntrySequence {
    private val isClosed: AtomicBoolean = atomic(false)
    private var instance: Iterator<DirEntry>? = null

    override fun iterator(): Iterator<DirEntry> {
        check(instance == null) { "Iterator should be used only once" }
        val firstEntry = when (startPosition) {
            is Cookie -> {
                // This works only on Linux. On other OSes location returned by the telldir is valid only within
                // the same opened descriptor DIR.
                seekdir(dir, startPosition.cookie)
                val cookiedEntry: ReadDirResult = posixReadDir(dir, directoryParent)
                if (cookiedEntry is ReadDirResult.Entry && cookiedEntry.entry.cookie == startPosition.cookie) {
                    posixReadDir(dir, directoryParent)
                } else {
                    cookiedEntry
                }
            }

            else -> {
                rewinddir(dir)
                posixReadDir(dir, directoryParent)
            }
        }
        val iterator = PosixDirectoryIterator(firstEntry, isClosed::value) {
            posixReadDir(dir, directoryParent)
        }
        instance = iterator
        return iterator
    }

    override fun close() {
        isClosed.value = true
        val resultCode = closedir(dir)
        if (resultCode != 0) {
            val err = errno
            throw IOException("Can not close directory: $err (${strerror(err)})")
        }
    }

    override fun toString(): String {
        return "LinuxDirEntrySequence($virtualPath, dir=$dir, isClosed=$isClosed)"
    }
}
