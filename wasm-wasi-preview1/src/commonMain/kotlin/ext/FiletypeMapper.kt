/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.model.Filetype.BLOCK_DEVICE
import at.released.weh.filesystem.model.Filetype.CHARACTER_DEVICE
import at.released.weh.filesystem.model.Filetype.DIRECTORY
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.model.Filetype.SOCKET_DGRAM
import at.released.weh.filesystem.model.Filetype.SOCKET_STREAM
import at.released.weh.filesystem.model.Filetype.SYMBOLIC_LINK
import at.released.weh.filesystem.model.Filetype.UNKNOWN
import at.released.weh.wasi.preview1.type.Filetype as WasiFiletype

internal fun Filetype.toWasiFiletype(): WasiFiletype = when (this) {
    UNKNOWN -> WasiFiletype.UNKNOWN
    BLOCK_DEVICE -> WasiFiletype.BLOCK_DEVICE
    CHARACTER_DEVICE -> WasiFiletype.CHARACTER_DEVICE
    DIRECTORY -> WasiFiletype.DIRECTORY
    REGULAR_FILE -> WasiFiletype.REGULAR_FILE
    SOCKET_DGRAM -> WasiFiletype.SOCKET_DGRAM
    SOCKET_STREAM -> WasiFiletype.SOCKET_STREAM
    SYMBOLIC_LINK -> WasiFiletype.SYMBOLIC_LINK
}
