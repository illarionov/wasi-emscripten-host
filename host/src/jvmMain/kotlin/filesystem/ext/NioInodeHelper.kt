/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.ext

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.filesystem.fdresource.nio.NioFileStat.ATTR_UNI_INO
import at.released.weh.filesystem.fdresource.nio.ReadAttributesError
import at.released.weh.filesystem.fdresource.nio.readAttributeMapIfSupported
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit

private const val FNV_OFFSET_BASIS = 0xcbf29ce484222325UL
private const val FNV_PRIME = 0x100000001b3UL

internal fun Path.readOrGenerateInode(
    basicFileAttributes: BasicFileAttributes,
    followSymlinks: Boolean,
): Either<ReadAttributesError, Long> = either {
    val unixAttrs = readAttributeMapIfSupported("unix:$ATTR_UNI_INO", followSymlinks).bind()
    readOrGenerateInode(basicFileAttributes, unixAttrs)
}

internal fun Path.readOrGenerateInode(
    basicFileAttributes: BasicFileAttributes,
    unixAttrs: Map<String, Any?>,
): Long {
    (unixAttrs[ATTR_UNI_INO] as? Long)?.let { return it }

    // A provider key identifies the file across renames and hard links, independently of its path.
    return when (val key = basicFileAttributes.fileKey()) {
        is Long -> key
        is String -> key.fnv1a64().toLong()
        null -> {
            // Unix ctime changes on metadata updates. Only use the provider's creation time here.
            val created = basicFileAttributes.creationTime().to(TimeUnit.NANOSECONDS)
            val pathHash = toAbsolutePath().toString().fnv1a64()
            ((pathHash xor created.toULong()) * FNV_PRIME).toLong()
        }
        // Opaque keys only guarantee a consistent hashCode for equal keys.
        else -> key.hashCode().toLong()
    }
}

// Hash UTF-16LE bytes without allocating a byte array for every directory entry.
@Suppress("MagicNumber")
private fun String.fnv1a64(): ULong {
    var hash = FNV_OFFSET_BASIS
    for (char in this) {
        hash = (hash xor (char.code and 0xff).toULong()) * FNV_PRIME
        hash = (hash xor (char.code ushr 8).toULong()) * FNV_PRIME
    }
    return hash
}
