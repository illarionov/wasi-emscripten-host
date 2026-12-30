/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions.mode

import at.released.weh.test.filesystem.assertions.mode.PosixFileModeBit.GROUP_WRITE
import at.released.weh.test.filesystem.assertions.mode.PosixFileModeBit.OTHER_WRITE
import at.released.weh.test.filesystem.assertions.mode.PosixFileModeBit.USER_WRITE
import kotlinx.io.files.Path

private val WRITE_PERMISSIONS = setOf(USER_WRITE, GROUP_WRITE, OTHER_WRITE)

internal expect fun Path.setFileMode(mode: Set<PosixFileModeBit>)

public actual var Path.isReadOnly: Boolean
    get() = USER_WRITE !in getFileMode()
    set(value) {
        val mode = getFileMode()
        setFileMode(if (value) mode - WRITE_PERMISSIONS else mode + USER_WRITE)
    }
