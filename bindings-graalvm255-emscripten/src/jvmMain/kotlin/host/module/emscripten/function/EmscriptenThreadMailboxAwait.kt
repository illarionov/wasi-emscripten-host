/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.module.emscripten.function

import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class EmscriptenThreadMailboxAwait(
    private val host: EmbedderHost,
) : ProxyExecutable {
    override fun execute(vararg args: Value) {
        host.rootLogger.v { "_emscripten_thread_mailbox_await(${args[0].asInt()}): skip, not implemented" }
    }
}
