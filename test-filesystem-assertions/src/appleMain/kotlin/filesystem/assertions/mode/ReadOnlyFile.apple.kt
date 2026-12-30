/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions.mode

import kotlinx.io.files.Path
import platform.posix.chmod
import platform.posix.errno

internal actual fun Path.setFileMode(mode: Set<PosixFileModeBit>) {
    check(chmod(toString(), mode.toPosixModeMask().toUShort()) == 0) {
        "Cannot change permissions on `$this`: error $errno"
    }
}
