/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.wasip1

import at.released.weh.bindings.graalvm255.memory.GraalvmWasiMemoryReader
import at.released.weh.bindings.graalvm255.memory.GraalvmWasiMemoryWriter
import at.released.weh.bindings.graalvm255.memory.GraalvmWasmHostMemoryAdapter
import at.released.weh.host.EmbedderHost

/** Used only while linking. The generated createFunction shares I/O helpers across related imports. */
internal class WasiFunctionFactory(
    val host: EmbedderHost,
    val memory: GraalvmWasmHostMemoryAdapter,
) {
    val reader: GraalvmWasiMemoryReader by lazy(LazyThreadSafetyMode.NONE) {
        GraalvmWasiMemoryReader(memory, host.fileSystem)
    }
    val writer: GraalvmWasiMemoryWriter by lazy(LazyThreadSafetyMode.NONE) {
        GraalvmWasiMemoryWriter(memory, host.fileSystem)
    }
}
