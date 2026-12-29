/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.PosixDirectoryId
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.fstat
import platform.posix.stat

internal fun NativeDirectoryFd.readDirectoryId(): PosixDirectoryId? = memScoped {
    val info = alloc<stat>()
    if (fstat(raw, info.ptr) == 0) {
        PosixDirectoryId(info.deviceId, info.st_ino.toLong())
    } else {
        null
    }
}

// dev_t is an Int on Apple platforms and a ULong on Linux.
internal expect val stat.deviceId: Long
