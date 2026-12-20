/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.pthread

import at.released.weh.bindings.graalvm255.ext.getArgAsInt
import at.released.weh.bindings.graalvm255.ext.getArgAsWasmPtr
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class PthreadCreateJs(
    private val pthread: () -> GraalvmPthreadManager,
) : ProxyExecutable {
    @Suppress("MagicNumber")
    override fun execute(vararg args: Value): Int = pthread().spawnThread(
        pthreadPtr = args.getArgAsWasmPtr(0),
        attr = args.getArgAsWasmPtr(1),
        startRoutine = args.getArgAsInt(2),
        arg = args.getArgAsWasmPtr(3),
    )
}
