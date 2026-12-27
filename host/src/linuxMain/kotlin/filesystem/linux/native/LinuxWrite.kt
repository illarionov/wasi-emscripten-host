/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.DiskQuota
import at.released.weh.filesystem.error.FileTooBig
import at.released.weh.filesystem.error.Interrupted
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NoSpace
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.Pipe
import at.released.weh.filesystem.error.WriteError
import at.released.weh.filesystem.linux.fdresource.LinuxFileFdResource.NativeFileChannel
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.CurrentPosition
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy.Position
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.nativefunc.callReadWrite
import at.released.weh.host.platform.linux.RWF_APPEND
import at.released.weh.host.platform.linux.SYS_pwritev2
import kotlinx.cinterop.CArrayPointer
import platform.posix.EAGAIN
import platform.posix.EBADF
import platform.posix.EDQUOT
import platform.posix.EFBIG
import platform.posix.EINTR
import platform.posix.EINVAL
import platform.posix.EIO
import platform.posix.ENOSPC
import platform.posix.ENOSYS
import platform.posix.EOPNOTSUPP
import platform.posix.EPERM
import platform.posix.EPIPE
import platform.posix.iovec
import platform.posix.pwritev
import platform.posix.syscall
import platform.posix.writev

internal fun linuxWrite(
    nativeChannel: NativeFileChannel,
    cIovecs: List<FileSystemByteBuffer>,
    strategy: ReadWriteStrategy,
): Either<WriteError, ULong> = when (strategy) {
    CurrentPosition -> linuxWriteChangePosition(nativeChannel.fd, nativeChannel.isInAppendMode, cIovecs)
    is Position -> linuxWriteDoNotChangePosition(nativeChannel.fd, strategy.position, cIovecs)
}.mapLeft { it.writevErrnoToWriteError(nativeChannel.fd, cIovecs) }

private fun linuxWriteChangePosition(
    nativeFd: NativeFileFd,
    isInAppendMode: Boolean,
    cIovecs: List<FileSystemByteBuffer>,
): Either<Int, ULong> = callReadWrite(nativeFd, cIovecs) { fd, iovecs, count ->
    if (isInAppendMode) {
        appendAtEnd(fd, iovecs, count)
    } else {
        writev(fd.fd, iovecs, count)
    }
}

private fun linuxWriteDoNotChangePosition(
    nativeFd: NativeFileFd,
    position: Long,
    cIovecs: List<FileSystemByteBuffer>,
): Either<Int, ULong> = callReadWrite(nativeFd, cIovecs) { fd, iovecs, count ->
    pwritev(fd.fd, iovecs, count, position)
}

/**
 * Appends the vectors in a single system call. `RWF_APPEND` selects EOF atomically
 * with the write. Offset `-1` advances the file position past the bytes written.
 */
private fun appendAtEnd(fd: NativeFileFd, iovecs: CArrayPointer<iovec>, count: Int): Long {
    // The raw pwritev2 syscall takes two offset arguments. On 64-bit Linux the low word holds the full offset.
    return syscall(SYS_pwritev2.toLong(), fd.fd, iovecs, count, -1L, 0L, RWF_APPEND)
}

private fun Int.writevErrnoToWriteError(
    fd: NativeFileFd,
    iovecs: List<FileSystemByteBuffer>,
): WriteError = when (this) {
    EAGAIN -> Again("Blocking write on non-blocking descriptor")
    EBADF -> BadFileDescriptor("Cannot write to $fd: bad file descriptor")
    EDQUOT -> DiskQuota("Cannot write to $fd: disk quota has been exhausted")
    EFBIG -> FileTooBig("Cannot write to $fd: file exceeds maximum size")
    EINTR -> Interrupted("Write operation interrupted on $fd")
    EINVAL -> InvalidArgument("Invalid argument in request `$fd, $iovecs`")
    EIO -> IoError("I/o error on write to $fd")
    ENOSPC -> NoSpace("Cannot write to $fd: no space")
    ENOSYS, EOPNOTSUPP -> NotSupported("Requested write operation is not supported on $fd")
    EPERM -> PermissionDenied("Cannot write to $fd: operation was prevented by a file seal")
    EPIPE -> Pipe("Cannot write to $fd: remove socked closed")
    else -> InvalidArgument("Write error. Errno: `$this`")
}
