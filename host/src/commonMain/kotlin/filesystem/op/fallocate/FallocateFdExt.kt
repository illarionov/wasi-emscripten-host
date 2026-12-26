/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.fallocate

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.FallocateError
import at.released.weh.filesystem.error.FileTooBig
import at.released.weh.filesystem.error.InvalidArgument

internal fun fallocateEndPosition(offset: Long, length: Long): Either<FallocateError, Long> = when {
    offset < 0 -> InvalidArgument("Incorrect offset $offset").left()
    length <= 0 -> InvalidArgument("Incorrect length $length").left()
    length > Long.MAX_VALUE - offset -> FileTooBig("Allocation end exceeds Long.MAX_VALUE").left()
    else -> (offset + length).right()
}
