/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.readdir

import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.readdir.DirEntry

/** Determines which parent a guest sees when `fd_readdir` lists an open directory. */
internal sealed interface DirectoryParent {
    /** Uses the host's entries for both `.` and `..`. */
    data object Native : DirectoryParent

    /** Reports the current directory's [inode] for both `.` and `..` to hide its host parent. */
    value class Self(val inode: Long) : DirectoryParent

    /** Reports an unknown inode for both entries when the current directory cannot be identified. */
    data object Unknown : DirectoryParent
}

/** Preserves the continuation [cookie] and skips the host lookup for synthetic entries. */
internal inline fun DirectoryParent.readEntry(
    name: String,
    cookie: Long,
    readNative: () -> DirEntry,
): DirEntry = if (name == "." || name == "..") {
    when (this) {
        DirectoryParent.Native -> readNative()
        is DirectoryParent.Self -> DirEntry(name, Filetype.DIRECTORY, inode, cookie)
        DirectoryParent.Unknown -> DirEntry(name, Filetype.DIRECTORY, 0L, cookie)
    }
} else {
    readNative()
}
