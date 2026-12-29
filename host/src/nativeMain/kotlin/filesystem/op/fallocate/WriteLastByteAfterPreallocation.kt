/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.fallocate

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.error.FallocateError
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer

/**
 * Reserving space does not extend the file. Write the last byte to set the new size
 * without changing the current file position. A failed write can leave the space reserved.
 */
internal inline fun writeLastByteAfterPreallocation(
    endPosition: Long,
    writeAt: (position: Long, buffers: List<FileSystemByteBuffer>) -> Either<FallocateError, ULong>,
): Either<FallocateError, Unit> = either {
    val written = writeAt(endPosition - 1, listOf(FileSystemByteBuffer(ByteArray(1)))).bind()
    if (written != 1UL) {
        raise(IoError("Expected to write the last byte of the file, wrote $written bytes"))
    }
}
