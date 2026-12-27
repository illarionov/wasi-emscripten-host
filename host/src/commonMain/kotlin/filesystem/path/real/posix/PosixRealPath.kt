/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.path.real.posix

import arrow.core.Either
import arrow.core.right
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.real.RealPath
import at.released.weh.filesystem.path.virtual.VirtualPath
import kotlinx.io.bytestring.ByteString
import kotlin.jvm.JvmInline

/**
 * Represents a Path in Unix-like File Systems
 *
 * Although Unix paths on some operating systems may not be a valid Unicode strings, this implementation only supports
 * valid Unicode paths.
 *
 * General Path Characteristics:
 *   * The directory separator is always a forward-slash (`/`)
 *   * Paths must be valid Unicode string
 *   * A null character (`\0`) is not allowed in a path.
 *   * An empty string is considered an invalid path
 *   * Absolute path is a path that starts with a forward-slash
 *   * The `.` entry refers to the current directory, while `..` refers to the parent directory
 *   * The maximum path length depends on the operating system and the file system.
 *
 * [PosixPathConverter] converts validated paths between the guest and POSIX representations.
 */
@JvmInline
internal value class PosixRealPath private constructor(
    private val virtualPath: VirtualPath,
) : RealPath {
    override val utf8Bytes: ByteString get() = virtualPath.utf8Bytes
    val kString: String get() = virtualPath.toString()

    override fun decodeToString(): Either<PathError.InvalidPathFormat, String> = kString.right()

    override fun toString(): String = kString

    /**
     * Converts paths without revalidating or re-encoding them. Both types share the same
     * validation rules and UTF-8 representation.
     */
    internal object PosixPathConverter {
        fun toRealPath(virtualPath: VirtualPath): PosixRealPath = PosixRealPath(virtualPath)

        fun toVirtualPath(path: PosixRealPath): VirtualPath = path.virtualPath
    }

    internal companion object : RealPath.Factory<PosixRealPath> {
        override fun create(bytes: ByteString): Either<PathError, PosixRealPath> =
            VirtualPath.create(bytes).map(PosixPathConverter::toRealPath)

        override fun create(path: String): Either<PathError, PosixRealPath> =
            VirtualPath.create(path).map(PosixPathConverter::toRealPath)
    }
}
