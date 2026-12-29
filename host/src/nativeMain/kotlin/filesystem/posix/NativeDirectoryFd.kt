/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix

/**
 * Identifies a directory used for path lookup and directory operations.
 * The host keeps directory descriptors separate from [NativeFileFd] because a directory
 * is a distinct resource. Only native filesystem calls treat both as POSIX descriptors.
 */
internal value class NativeDirectoryFd(
    val raw: Int,
) {
    public companion object {
        val CURRENT_WORKING_DIRECTORY = NativeDirectoryFd(-100)
    }
}

/** Identifies the same directory across independent opens, even after the original descriptor is closed. */
internal data class PosixDirectoryId(
    val device: Long,
    val inode: Long,
)
