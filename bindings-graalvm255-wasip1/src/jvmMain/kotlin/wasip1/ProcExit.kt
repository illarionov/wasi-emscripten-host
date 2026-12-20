/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.wasip1

import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.graalvm.wasm.WasmContext

internal object ProcExit : ProxyExecutable {
    override fun execute(vararg arguments: Value) {
        // Use the same exit mechanism as GraalWasm's built-in WASI so callers get PolyglotException.isExit.
        WasmContext.get(null).environment().context.closeExited(null, arguments[0].asInt())
    }
}
