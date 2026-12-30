/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.path.real.windows

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.path.PathError

internal fun normalizeWindowsPath(
    path: String,
    failOnOutsideOfRoot: Boolean = true,
    type: WindowsPathType = getWindowsPathType(path),
): Either<PathError, String> = if (type.usesDosNormalization) {
    val prefix = path.substring(0, type.prefixLength).replace('/', '\\')
    normalizeDosPath(path.substring(type.prefixLength), prefix, failOnOutsideOfRoot)
} else {
    path.right()
}

/** Resolves a guest's relative components without applying DOS normalization to the host directory name. */
internal fun WindowsRealPath.resolveRelativePath(path: String): Either<PathError, WindowsRealPath> =
    normalizeDosPath(path, base = this).flatMap(WindowsRealPath::create)

private fun normalizeDosPath(
    path: String,
    prefix: String = "",
    failOnOutsideOfRoot: Boolean = true,
    base: WindowsRealPath? = null,
): Either<PathError, String> {
    var directory = base
    val components: MutableList<String> = mutableListOf()
    path.split('/', '\\').forEach { component ->
        when (component) {
            "", "." -> Unit
            ".." -> if (components.isNotEmpty()) {
                components.removeAt(components.lastIndex)
            } else if (directory != null || failOnOutsideOfRoot) {
                directory = directory?.parent
                    ?: return PathError.PathOutsideOfRootPath("Path was outside the root during normalization").left()
            }

            else -> components.add(component)
        }
    }
    if (components.isNotEmpty()) {
        components[components.lastIndex] = components.last().trimTrailingDotsSpaces()
    }

    val trailingSeparator = path.endsWith('\\') || path.endsWith('/')
    return joinDosPath(directory, prefix, components, trailingSeparator).right()
}

private fun joinDosPath(
    directory: WindowsRealPath?,
    prefix: String,
    components: List<String>,
    trailingSeparator: Boolean,
): String = buildString {
    if (directory != null) {
        append(directory.kString)
        if (components.isNotEmpty() && !directory.isDirectoryRequest) append('\\')
    }
    components.joinTo(this, "\\", prefix = prefix)
    if (trailingSeparator && !endsWith('\\')) append('\\')
}

private fun String.trimTrailingDotsSpaces(): String {
    val searchRange = indices.reversed()
    if (searchRange.isEmpty()) {
        return this
    }
    val lastNonSpace = searchRange.find {
        val ch = this[it]
        ch != ' ' && ch != '.'
    }
    return when (lastNonSpace) {
        null -> this
        else -> this.substring(0, lastNonSpace + 1)
    }
}
