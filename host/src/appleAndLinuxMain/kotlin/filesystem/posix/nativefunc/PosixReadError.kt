/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.Interrupted
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.ReadError
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.posix.NativeFileFd
import platform.posix.EAGAIN
import platform.posix.EBADF
import platform.posix.EINTR
import platform.posix.EINVAL
import platform.posix.EIO
import platform.posix.EISDIR

internal fun Int.errnoToReadError(
    fd: NativeFileFd,
    iovecs: List<FileSystemByteBuffer>,
): ReadError = when (this) {
    EAGAIN -> Again("Read would block on $fd")
    EBADF -> BadFileDescriptor("Can not read on $fd")
    EINTR -> Interrupted("Read operation interrupted on $fd")
    EINVAL -> InvalidArgument("Invalid argument in request `$fd, $iovecs`")
    EIO -> IoError("I/O error on read from $fd")
    EISDIR -> PathIsDirectory("$fd refers to directory")
    else -> InvalidArgument("Read error. Errno: `$this`")
}
