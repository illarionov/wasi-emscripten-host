/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("KDOC_NO_CONSTRUCTOR_PROPERTY_WITH_COMMENT")

package at.released.weh.filesystem.path.virtual

import arrow.core.Either
import arrow.core.left
import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.real.posix.PosixPathValidator
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.isNotEmpty
import kotlinx.io.bytestring.unsafe.UnsafeByteStringApi
import kotlinx.io.bytestring.unsafe.UnsafeByteStringOperations
import kotlin.jvm.JvmStatic

/**
 * Path within the virtual file system.
 *
 * Paths follow the [WASI model](https://github.com/WebAssembly/wasi-filesystem/blob/main/wit/types.wit#L9-L20).
 * A path is a sequence of Unicode Scalar Values (USVs) with `/` as the directory separator.
 * WASI requires paths relative to a base directory. [VirtualPath] also accepts absolute paths.
 *
 * Equality compares UTF-8 bytes.
 * Case and Unicode normalization are preserved, even if the host file system treats two names as equivalent.
 * The underlying file system may impose restrictions on the path length and the set of allowed characters.
 *
 * This class provides only basic validity and structural correctness of the path's byte representation (similar to
 * validating a query string). It does not guarantee that the path exists on a specific file system, nor that querying
 * the file system using this path will succeed.
 */
public class VirtualPath private constructor(
    /**
     * UTF-8 representation of path. Not null terminated.
     */
    public val utf8Bytes: ByteString,
    private val utf8String: String,
) {
    /**
     * Number of bytes to represent the path in UTF8. Not null terminated
     */
    public val utf8SizeBytes: Int = utf8Bytes.size

    init {
        check(utf8Bytes.isNotEmpty())
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) {
            return true
        }
        if (other == null || this::class != other::class) {
            return false
        }

        other as VirtualPath

        return utf8Bytes == other.utf8Bytes
    }

    override fun toString(): String = utf8String

    override fun hashCode(): Int {
        return utf8Bytes.hashCode()
    }

    public companion object {
        @JvmStatic
        @OptIn(UnsafeByteStringApi::class)
        public fun create(string: String): Either<PathError, VirtualPath> {
            return PosixPathValidator.validate(string).map {
                val bytes = try {
                    string.encodeToByteArray(throwOnInvalidSequence = true)
                } catch (_: CharacterCodingException) {
                    return PathError.InvalidPathFormat("Path is not a valid Unicode string").left()
                }
                VirtualPath(UnsafeByteStringOperations.wrapUnsafe(bytes), string)
            }
        }

        internal fun create(bytes: ByteString): Either<PathError, VirtualPath> {
            return PosixPathValidator.decodeAndValidate(bytes).map { decoded ->
                VirtualPath(bytes, decoded)
            }
        }

        /**
         * Takes ownership of [bytes]. The caller must never modify the array again.
         * Malformed UTF-8 is rejected to avoid resolving a different file.
         */
        @InternalWasiEmscriptenHostApi
        @OptIn(UnsafeByteStringApi::class)
        public fun decodeOwnedUtf8(bytes: ByteArray): Either<PathError, VirtualPath> {
            return create(UnsafeByteStringOperations.wrapUnsafe(bytes))
        }

        @InternalWasiEmscriptenHostApi
        public fun VirtualPath.isDirectoryRequest(): Boolean = utf8String.last() == '/'
        public fun VirtualPath.isAbsolute(): Boolean = utf8String.first() == '/'
    }
}
