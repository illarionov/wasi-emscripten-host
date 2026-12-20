/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.module.emscripten.function

import at.released.weh.bindings.graalvm255.memory.GraalvmWasmHostMemoryAdapter
import at.released.weh.emcripten.runtime.function.EmscriptenResizeHeapFunctionHandle.Companion.calculateNewSizePages
import at.released.weh.wasm.core.memory.Pages
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class EmscriptenResizeHeap(
    private val memory: GraalvmWasmHostMemoryAdapter,
) : ProxyExecutable {
    override fun execute(vararg args: Value): Int {
        val requestedSize = args[0].asInt().toUInt().toLong()
        val currentPages = Pages(memory.sizeInPages)
        val maxPages = Pages(memory.maxSizeInPages)
        if (requestedSize <= currentPages.inBytes || requestedSize > maxPages.inBytes) {
            return 0
        }

        val newSizePages = calculateNewSizePages(requestedSize, currentPages, maxPages)
        val previousSize = memory.grow(newSizePages.count - currentPages.count)
        return if (previousSize < 0) 0 else 1
    }
}
