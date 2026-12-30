/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions.mode

import kotlinx.io.files.Path
import platform.windows.FILE_ATTRIBUTE_READONLY
import platform.windows.GetFileAttributesW
import platform.windows.SetFileAttributesW

public actual var Path.isReadOnly: Boolean
    get() = attributes() and FILE_ATTRIBUTE_READONLY.toUInt() != 0U
    set(value) {
        val mask = FILE_ATTRIBUTE_READONLY.toUInt()
        val updated = if (value) attributes() or mask else attributes() and mask.inv()
        check(SetFileAttributesW(toString(), updated) != 0)
    }

private fun Path.attributes(): UInt = GetFileAttributesW(toString()).also { check(it != UInt.MAX_VALUE) }
