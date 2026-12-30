/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions.mode

import kotlinx.io.files.Path

/**
 * Controls the DOS read-only attribute on Windows. On POSIX, reads the owner's write permission,
 * clears all write permissions when set to true and grants owner write permission when set to false.
 * Available on JVM and Kotlin/Native.
 */
public expect var Path.isReadOnly: Boolean
