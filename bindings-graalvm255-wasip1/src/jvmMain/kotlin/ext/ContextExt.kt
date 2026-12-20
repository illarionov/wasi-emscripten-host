/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.ext

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import org.graalvm.polyglot.Context
import org.graalvm.wasm.WasmContext

@InternalWasiEmscriptenHostApi
public inline fun <R> Context.withWasmContext(
    code: (wasmContext: WasmContext) -> R,
): R {
    enter()
    try {
        return code(WasmContext.get(null))
    } finally {
        leave()
    }
}
