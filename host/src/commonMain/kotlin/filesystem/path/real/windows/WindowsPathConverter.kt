/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.path.real.windows

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.real.windows.WindowsRealPath.Companion.pathNoPrefix
import at.released.weh.filesystem.path.virtual.VirtualPath

internal object WindowsPathConverter {
    /**
     * Prepares a relative path for the component-by-component WASI resolver.
     * Both Windows separators must be visible to it. Keep dots until after symlink expansion.
     */
    internal fun relativePathForLookup(path: VirtualPath): Either<PathError, VirtualPath> {
        val name = path.toString()
        return when {
            getWindowsPathType(name) != WindowsPathType.RELATIVE ->
                PathError.AbsolutePath("Expected a path relative to the base directory").left()
            '\\' in name -> VirtualPath.create(normalizeVirtualPathSlashes(name))
            else -> path.right()
        }
    }

    internal fun toVirtualPath(
        realPath: WindowsRealPath,
        dropWindowsPrefix: Boolean = true,
    ): Either<PathError, VirtualPath> {
        val realPathString = if (dropWindowsPrefix) {
            realPath.pathNoPrefix
        } else {
            realPath.kString
        }

        val unixPath = normalizeVirtualPathSlashes(realPathString)
        return VirtualPath.create(unixPath)
    }

    /**
     * Converts a guest path to a Windows path. Device namespace prefixes belong to host paths.
     * Set [normalize] to false for symlink targets to preserve relative components such as `..`.
     *
     * Examples:
     * * Virtual path: `/Windows/System32`, Windows Real Path: `\Windows\System32`
     * * Virtual path: `D:/Users/Public`, Windows real path: `D:\Users\Public`
     */
    internal fun fromVirtualPath(
        path: VirtualPath,
        normalize: Boolean = true,
    ): Either<PathError, WindowsRealPath> {
        return WindowsRealPath.create(normalizeWindowsSlashes(path.toString())).flatMap { real ->
            when {
                !real.type.usesDosNormalization -> PathError.InvalidPathFormat("Invalid Windows guest path").left()
                normalize -> real.normalize()
                else -> real.right()
            }
        }
    }

    internal fun normalizeVirtualPathSlashes(
        path: String,
    ): String = path.replace('\\', '/')

    private fun normalizeWindowsSlashes(path: String): String = path.replace('/', '\\')
}
