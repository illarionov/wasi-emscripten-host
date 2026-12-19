/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.module.emscripten.function

import at.released.weh.bindings.chasm.memory.ChasmMemoryProvider
import at.released.weh.bindings.chasm.module.emscripten.HostFunctionProvider
import at.released.weh.common.api.Logger
import at.released.weh.emcripten.runtime.function.EmscriptenResizeHeapFunctionHandle.Companion.calculateNewSizePages
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.memory.Pages
import at.released.weh.wasm.core.memory.WASM_MEMORY_32_MAX_PAGES
import at.released.weh.wasm.core.memory.WASM_MEMORY_PAGE_SIZE
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.writeI32

internal class EmscriptenResizeHeap(
    host: EmbedderHost,
    memoryProvider: ChasmMemoryProvider,
) : HostFunctionProvider {
    private val logger: Logger = host.rootLogger.withTag("wasm-func:emscripten_resize_heap")

    override val function: HostFunction = HostFunction { args, results ->
        val requestedSize = args.readI32(0).toUInt().toLong()
        val memory = memoryProvider.forCaller()
        val oldPages = Pages(memory.byteSize.toUInt().toLong() / WASM_MEMORY_PAGE_SIZE)
        if (requestedSize <= oldPages.inBytes) {
            results.writeI32(0, 1)
            return@HostFunction
        }

        val target = calculateNewSizePages(requestedSize, oldPages, WASM_MEMORY_32_MAX_PAGES)
        val minimumPages = (requestedSize + WASM_MEMORY_PAGE_SIZE - 1) / WASM_MEMORY_PAGE_SIZE
        // The module's limit may allow the requested size but reject the extra growth.
        val grown = memory.grow((target.count - oldPages.count).toInt()) >= 0 ||
                (minimumPages < target.count && memory.grow((minimumPages - oldPages.count).toInt()) >= 0)
        if (!grown) {
            logger.e { "Cannot enlarge memory to $requestedSize bytes" }
        }
        results.writeI32(0, if (grown) 1 else 0)
    }
}
