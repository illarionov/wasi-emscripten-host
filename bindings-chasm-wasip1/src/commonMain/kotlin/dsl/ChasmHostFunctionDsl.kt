/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.dsl

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.common.api.WasiEmscriptenHostDsl
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.Memory as ChasmMemory

@WasiEmscriptenHostDsl
public class ChasmHostFunctionDsl @InternalWasiEmscriptenHostApi constructor() {
    /**
     * Implementation of a host object that provides access from the WebAssembly to external host resources.
     */
    public var host: EmbedderHost? = null

    /**
     * Selects a memory from this store for WASI and Emscripten operations.
     * By default host calls use memory 0 of the calling module. Outside host calls, Emscripten
     * uses the export named `memory` or the first exported memory.
     */
    public var memoryProvider: (Store.() -> ChasmMemory)? = null
}
