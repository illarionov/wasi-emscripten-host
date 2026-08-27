/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.posix.NativeFileFd
import kotlinx.cinterop.CArrayPointer
import kotlinx.cinterop.Pinned
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pin
import platform.posix.NULL
import platform.posix.errno
import platform.posix.iovec

internal fun callReadWrite(
    fd: NativeFileFd,
    iovecs: List<FileSystemByteBuffer>,
    block: (fd: NativeFileFd, iovecs: CArrayPointer<iovec>, size: Int) -> Long,
): Either<Int, ULong> {
    val bytesMoved = memScoped {
        val size = iovecs.size
        val posixIovecs: CArrayPointer<iovec> = allocArray(size)
        iovecs.withPinnedByteArrays { pinnedByteArrayAt ->
            iovecs.forEachIndexed { index, vec ->
                posixIovecs[index].apply {
                    val pinnedByteArray = pinnedByteArrayAt(index)
                    if (pinnedByteArray != null && vec.length != 0) {
                        iov_base = pinnedByteArray.addressOf(vec.offset)
                        iov_len = vec.length.toULong()
                    } else {
                        iov_base = NULL
                        iov_len = 0U
                    }
                }
            }
            block(fd, posixIovecs, size)
        }
    }

    return if (bytesMoved >= 0) {
        bytesMoved.toULong().right()
    } else {
        errno.left()
    }
}

private inline fun <R : Any> List<FileSystemByteBuffer>.withPinnedByteArrays(
    block: (pinnedByteArrayAt: (Int) -> Pinned<ByteArray>?) -> R,
): R {
    val sharedBacking = firstOrNull { it.length != 0 }?.array
    if (sharedBacking != null && all { it.length == 0 || it.array === sharedBacking }) {
        val pinned = sharedBacking.pin()
        return try {
            block { pinned }
        } finally {
            pinned.unpin()
        }
    }

    val pinnedByteArrays: List<Pinned<ByteArray>?> = map {
        if (it.length != 0) {
            it.array.pin()
        } else {
            null
        }
    }
    return try {
        block(pinnedByteArrays::get)
    } finally {
        pinnedByteArrays.forEach { it?.unpin() }
    }
}
