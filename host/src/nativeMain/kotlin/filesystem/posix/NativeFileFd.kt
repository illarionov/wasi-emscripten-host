/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix

/**
 * Identifies an open file. The host models files and directories as separate resources,
 * so a file descriptor cannot be used as a [NativeDirectoryFd] for path lookup.
 * Only the native filesystem calls use the platform's shared descriptor representation.
 */
internal value class NativeFileFd(
    val fd: Int,
)
