/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.testutil

import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

internal actual fun Path.writeTestFile(content: Sink.() -> Unit) {
    SystemFileSystem.sink(this).buffered().use(content)
}

internal actual fun Path.readTestFile(): String = SystemFileSystem.source(this).buffered().use { it.readString() }
