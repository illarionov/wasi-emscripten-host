/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.Overflow
import at.released.weh.filesystem.error.SeekError
import at.released.weh.filesystem.model.Whence
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.ext.errnoToSeekError
import at.released.weh.filesystem.posix.ext.toPosixWhence
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.EINVAL
import platform.posix.SEEK_CUR
import platform.posix.errno
import platform.posix.fstat
import platform.posix.lseek
import platform.posix.stat

internal fun posixSeek(
    fd: NativeFileFd,
    fileDelta: Long,
    whence: Whence,
): Either<SeekError, Long> {
    val offset = lseek(fd.fd, fileDelta, whence.toPosixWhence())
    if (offset >= 0) {
        return offset.right()
    }

    // Linux can report EINVAL when a relative seek overflows. Check the base only on failure
    // so successful seeks still take one syscall. Save errno before querying the descriptor.
    val error = errno
    return if (error == EINVAL && fileDelta > 0 && wouldOverflow(fd, fileDelta, whence)) {
        Overflow("Resulting offset is out of range.").left()
    } else {
        error.errnoToSeekError().left()
    }
}

private fun wouldOverflow(fd: NativeFileFd, delta: Long, whence: Whence): Boolean {
    val base = when (whence) {
        Whence.SET -> return false
        Whence.CUR -> lseek(fd.fd, 0, SEEK_CUR)
        Whence.END -> memScoped {
            val info = alloc<stat>()
            if (fstat(fd.fd, info.ptr) != 0) return false
            info.st_size
        }
    }
    return base > Long.MAX_VALUE - delta
}
