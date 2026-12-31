/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import arrow.core.Either
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FdflagsType
import at.released.weh.filesystem.model.FileMode
import at.released.weh.filesystem.op.opencreate.OpenFileFlags
import at.released.weh.filesystem.op.opencreate.OpenFileFlagsType
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd

/** Opens a path relative to a directory using the platform's native open operation. */
internal fun interface PosixOpenCommand {
    operator fun invoke(
        baseDirectoryFd: NativeDirectoryFd,
        path: PosixRealPath,
        @OpenFileFlagsType flags: OpenFileFlags,
        @FdflagsType fdFlags: Fdflags,
        @FileMode mode: Int?,
    ): Either<OpenError, Int>
}
