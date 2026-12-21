/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm

import at.released.weh.emcripten.runtime.function.EmscriptenResizeHeapFunctionHandle.Companion.calculateNewSizePages
import at.released.weh.wasm.core.memory.Pages
import at.released.weh.wasm.core.memory.WASM_MEMORY_32_MAX_PAGES
import at.released.weh.wasm.core.memory.WASM_MEMORY_PAGE_SIZE
import io.heapy.kwasm.MemoryInstance

internal fun MemoryInstance.resizeHeap(requestedSize: Long): Int {
    if (requestedSize <= byteSize) {
        return 1
    }

    val current = Pages(sizeInPages.toLong())
    val target = calculateNewSizePages(requestedSize, current, WASM_MEMORY_32_MAX_PAGES)
    if (grow(target.count - current.count) >= 0) {
        return 1
    }

    // A module limit may rule out spare capacity but still allow the exact request.
    val minimum = (requestedSize + WASM_MEMORY_PAGE_SIZE - 1) / WASM_MEMORY_PAGE_SIZE
    return if (minimum < target.count && grow(minimum - current.count) >= 0) {
        1
    } else {
        0
    }
}
