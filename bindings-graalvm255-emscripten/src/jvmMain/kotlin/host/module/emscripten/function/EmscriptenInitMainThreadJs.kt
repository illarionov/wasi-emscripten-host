/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.module.emscripten.function

import at.released.weh.bindings.graalvm255.ext.getArgAsWasmPtr
import at.released.weh.emcripten.runtime.export.pthread.PthreadManager
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class EmscriptenInitMainThreadJs(
    private val pthread: () -> PthreadManager,
) : ProxyExecutable {
    override fun execute(vararg args: Value) {
        pthread().initMainThreadJs(args.getArgAsWasmPtr(0))
    }
}
