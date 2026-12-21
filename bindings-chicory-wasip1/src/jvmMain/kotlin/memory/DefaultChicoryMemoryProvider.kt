/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.memory

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.wasm.core.WasmModules.DEFAULT_MEMORY_EXPORT_NAME
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.wasm.types.ExternalType

@InternalWasiEmscriptenHostApi
public class DefaultChicoryMemoryProvider : ChicoryMemoryProvider {
    // Host imports can be reused by different instances of the same or another module.
    @Volatile
    private var cached: Pair<Instance, ChicoryMemoryAdapter>? = null

    override fun get(instance: Instance): ChicoryMemoryAdapter {
        val previous = cached
        if (previous != null && previous.first === instance) {
            return previous.second
        }
        val adapter = ChicoryMemoryAdapter(instance.memory(instance.hostMemoryIndex()))
        cached = instance to adapter
        return adapter
    }

    private fun Instance.hostMemoryIndex(): Int {
        val exports = module().exportSection()
        for (index in 0 until exports.exportCount()) {
            val export = exports.getExport(index)
            if (export.name() == DEFAULT_MEMORY_EXPORT_NAME) {
                check(export.exportType() == ExternalType.MEMORY) { "The `memory` export must be a memory" }
                return export.index()
            }
        }
        return 0
    }
}
