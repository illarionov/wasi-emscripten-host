/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions.mode

import kotlinx.io.files.Path
import java.io.File
import java.nio.file.Files

public actual var Path.isReadOnly: Boolean
    get() = if (isPosixFileModeSupported) {
        PosixFileModeBit.USER_WRITE !in getFileMode()
    } else {
        Files.getAttribute(File(toString()).toPath(), "dos:readonly") as Boolean
    }
    set(value) {
        val file = File(toString())
        check(if (value) file.setReadOnly() else file.setWritable(true)) {
            "Cannot set read-only status on `$this` to $value"
        }
    }
