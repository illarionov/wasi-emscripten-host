/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.path.real.posix

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import at.released.weh.filesystem.path.PathError
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.unsafe.UnsafeByteStringApi
import kotlinx.io.bytestring.unsafe.UnsafeByteStringOperations

internal object PosixPathValidator {
    @OptIn(UnsafeByteStringApi::class)
    fun decodeAndValidate(bytes: ByteString): Either<PathError, String> {
        val decoded: String
        try {
            UnsafeByteStringOperations.withByteArrayUnsafe(bytes) { array ->
                decoded = array.decodeToString(throwOnInvalidSequence = true)
            }
        } catch (_: CharacterCodingException) {
            return PathError.InvalidPathFormat("Path is not a valid Unicode string").left()
        }
        return validate(decoded).map { decoded }
    }

    fun validate(path: String): Either<PathError, Unit> = either {
        if (path.isEmpty()) {
            raise(PathError.EmptyPath("Path is empty"))
        }

        if (path.contains(0.toChar())) {
            raise(PathError.InvalidPathFormat("Null character is not allowed in path"))
        }
    }
}
