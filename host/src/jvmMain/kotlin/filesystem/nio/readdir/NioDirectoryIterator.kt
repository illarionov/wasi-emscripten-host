/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio.readdir

import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.path.real.nio.decodePathOrNull
import java.nio.file.Path

internal class NioDirectoryIterator(
    private val rootPath: Path,
    private val directoryIterator: Iterator<Path>,
    private val dirEntryReader: (name: String, realPath: Path, cookie: Long) -> DirEntry = ::readDirEntry,
) : AbstractIterator<DirEntry>() {
    override fun computeNext() {
        while (directoryIterator.hasNext()) {
            val path = directoryIterator.next()
            val relative = if (path.isAbsolute) {
                rootPath.relativize(path)
            } else {
                path
            }
            val name = relative.decodePathOrNull() ?: continue
            setNext(dirEntryReader(name, path, 0))
            return
        }
        done()
    }
}
