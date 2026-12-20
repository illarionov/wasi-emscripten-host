/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.module.emscripten.function

import at.released.weh.bindings.graalvm255.ext.getArgAsInt
import at.released.weh.bindings.graalvm255.ext.getArgAsLong
import at.released.weh.bindings.graalvm255.ext.getArgAsWasmPtr
import at.released.weh.emcripten.runtime.function.MmapJsFunctionHandle
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class MmapJs(
    host: EmbedderHost,
) : ProxyExecutable {
    private val handle = MmapJsFunctionHandle(host)

    @Suppress("MagicNumber")
    override fun execute(vararg args: Value) = handle.execute(
        len = args.getArgAsInt(0),
        prot = args.getArgAsInt(1),
        flags = args.getArgAsInt(2),
        fd = args.getArgAsInt(3),
        offset = args.getArgAsLong(4),
        pAllocated = args.getArgAsWasmPtr(5),
        pAddr = args.getArgAsWasmPtr(6),
    )
}
