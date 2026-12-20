/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value

public class GraalvmEmscriptenWorkerThreadInstaller internal constructor(
    private val parent: GraalvmEmscriptenEnvironment,
    private val context: Context,
    private val host: EmbedderHost,
    private val envModuleName: String,
    private val wasiModuleName: String?,
    private val modules: Map<String, GraalvmHostModule>,
) {
    /** Compile the same source in the worker's context before calling this method. */
    public fun instantiate(module: Value): GraalvmEmscriptenEnvironment = instantiateEmscripten(
        context = context,
        module = module,
        host = host,
        envModuleName = envModuleName,
        wasiModuleName = wasiModuleName,
        modules = modules,
        memorySource = parent.memory.sharedMemory(context),
        parent = parent,
    )
}
