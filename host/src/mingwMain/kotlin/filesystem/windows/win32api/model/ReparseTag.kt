/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows.win32api.model

import platform.windows.IO_REPARSE_TAG_SYMLINK

// IsReparseTagNameSurrogate in winnt.h marks a reparse point that represents another named object.
private const val NAME_SURROGATE = 0x20000000U

internal value class ReparseTag(
    val code: UInt,
) {
    val isSymlink: Boolean get() = code == IO_REPARSE_TAG_SYMLINK
    val isNameSurrogate: Boolean get() = code and NAME_SURROGATE != 0U
}
