/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.pthread.threadfactory

import at.released.weh.bindings.graalvm255.ext.getArgAsWasmPtr
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class UseManagedThreadPthreadRoutineAdapter(
    private val host: EmbedderHost,
) : ProxyExecutable {
    override fun execute(vararg args: Value): Int {
        val arg = args.getArgAsWasmPtr(0)
        host.rootLogger.v { "Managed thread start_routine called with arg $arg. Do nothing." }
        return 0
    }
}
