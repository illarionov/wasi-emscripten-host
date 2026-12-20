/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.module.emscripten.function

import at.released.weh.bindings.graalvm255.ext.getArgAsInt
import at.released.weh.bindings.graalvm255.ext.getArgAsLong
import at.released.weh.bindings.graalvm255.ext.getArgAsWasmPtr
import at.released.weh.emcripten.runtime.function.MunapJsFunctionHandle
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class MunapJs(
    host: EmbedderHost,
) : ProxyExecutable {
    private val handle = MunapJsFunctionHandle(host)

    @Suppress("MagicNumber")
    override fun execute(vararg args: Value) = handle.execute(
        addr = args.getArgAsWasmPtr(0),
        len = args.getArgAsInt(1),
        prot = args.getArgAsInt(2),
        flags = args.getArgAsInt(3),
        fd = args.getArgAsInt(4),
        offset = args.getArgAsLong(5),
    )
}
