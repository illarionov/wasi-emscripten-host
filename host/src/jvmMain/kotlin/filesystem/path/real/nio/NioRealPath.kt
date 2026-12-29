/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("WRONG_ORDER_IN_CLASS_LIKE_STRUCTURES")

package at.released.weh.filesystem.path.real.nio

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.RealPath
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import java.io.IOError
import java.io.IOException
import java.nio.file.FileSystem
import java.nio.file.FileSystems
import java.nio.file.InvalidPathException
import java.nio.file.Path

internal class NioRealPath private constructor(
    val nio: Path,
) : RealPath {
    internal val kString: String get() = nio.toString()
    override val utf8Bytes: ByteString by lazy(LazyThreadSafetyMode.PUBLICATION) {
        kString.encodeToByteString()
    }
    val isAbsolute: Boolean get() = nio.isAbsolute

    val isDirectoryRequest: Boolean = kString.last().let {
        it == '\\' || it == '/'
    }

    /** Resolves aliases left to the NIO provider, keeping the original path if the lookup fails. */
    fun canonicalPath(preserveBasename: Boolean = false): NioRealPath = try {
        val parent = nio.parent
        if (preserveBasename && parent != null) {
            NioRealPath(parent.toRealPath().resolve(nio.fileName))
        } else {
            NioRealPath(nio.toRealPath())
        }
    } catch (_: IOException) {
        this
    }

    /** Maps this path from the moved subtree rooted at [source] to its new location. */
    fun moveTo(source: NioRealPath, target: NioRealPath): NioRealPath =
        if (this == source) target else NioRealPath(target.nio.resolve(source.nio.relativize(nio)))

    override fun decodeToString(): Either<PathError.InvalidPathFormat, String> {
        return nio.decodePathOrNull()?.right() ?: PathError.InvalidPathFormat("Invalid file name").left()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) {
            return true
        }
        if (javaClass != other?.javaClass) {
            return false
        }

        other as NioRealPath

        return nio == other.nio
    }

    override fun hashCode(): Int {
        return nio.hashCode()
    }

    internal class NioRealPathFactory(
        private val fileSystem: FileSystem = FileSystems.getDefault(),
    ) : RealPath.Factory<NioRealPath> {
        override fun create(bytes: ByteString): Either<PathError, NioRealPath> {
            return Either.Companion.catch { bytes.toByteArray().decodeToString(throwOnInvalidSequence = true) }
                .mapLeft { PathError.InvalidPathFormat("Path is not a valid Unicode string") }
                .flatMap<PathError, String, NioRealPath>(::create)
        }

        override fun create(path: String): Either<PathError, NioRealPath> {
            return NioRealPath(fileSystem.getPath(path)).right()
        }

        fun create(path: Path): NioRealPath = NioRealPath(path)
    }

    internal companion object {
        fun NioRealPath.resolveAbsolutePath(): NioRealPath = NioRealPath(nio.toAbsolutePath())

        fun resolve(
            pathToResolve: NioRealPath,
            basePath: NioRealPath,
        ): Either<ResolvePathError, NioRealPath> {
            return Either.catch {
                NioRealPath(basePath.nio.resolve(pathToResolve.nio))
            }.mapLeft { ex ->
                when (ex) {
                    is InvalidPathException -> PathError.InvalidPathFormat("Can not resolve path `$pathToResolve`")
                    is IOError -> PathError.IoError(ex.message.toString())
                    else -> throw ex
                }
            }
        }
    }
}

internal fun Path.decodePathOrNull(): String? {
    val name = toString()
    if (name.any(Char::isSurrogate) && !Charsets.UTF_8.newEncoder().canEncode(name)) return null
    // Unix providers may replace malformed bytes with U+FFFD. A literal U+FFFD survives a round trip.
    if ('\uFFFD' !in name) return name
    return try {
        name.takeIf { fileSystem.getPath(it) == this }
    } catch (_: InvalidPathException) {
        null
    }
}
