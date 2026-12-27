/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

/**
 * Holds a temporary `O_PATH` reference to a resolved file, directory or symbolic link.
 * Only operations that accept an `O_PATH` descriptor can use it.
 */
internal value class LinuxPathFd(val raw: Int) : AutoCloseable {
    override fun close() {
        platform.posix.close(raw)
    }
}
