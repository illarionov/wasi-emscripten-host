/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.nativefunc

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.ResolveRelativePathErrors
import at.released.weh.filesystem.path.real.windows.WindowsPathConverter
import at.released.weh.filesystem.path.real.windows.WindowsPathType.RELATIVE
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.windows.win32api.deviceiocontrol.getReparsePoint
import platform.windows.HANDLE

/** Reads the target as the guest sees it, without following the link. */
internal fun windowsReadLink(handle: HANDLE): Either<ResolveRelativePathErrors, VirtualPath> =
    handle.getReparsePoint().flatMap { target ->
        if (target.type == RELATIVE) {
            WindowsPathConverter.toVirtualPath(target).mapLeft { InvalidArgument(it.message) }
        } else {
            NotCapable("Expected a relative symlink target").left()
        }
    }
