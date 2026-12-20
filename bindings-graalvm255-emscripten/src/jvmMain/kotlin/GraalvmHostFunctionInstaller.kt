/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import at.released.weh.bindings.graalvm255.host.module.emscripten.EmscriptenEnvModuleBuilder
import at.released.weh.bindings.graalvm255.memory.GraalvmWasmHostMemoryAdapter
import at.released.weh.bindings.graalvm255.memory.MemorySource
import at.released.weh.bindings.graalvm255.memory.instantiateWasmModule
import at.released.weh.common.api.WasiEmscriptenHostDsl
import at.released.weh.host.EmbedderHost
import at.released.weh.host.EmbedderHostBuilder
import at.released.weh.wasm.core.WasmModules.ENV_MODULE_NAME
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value

/** Creates Emscripten instances with both env and WASI Preview 1 imports. */
public class GraalvmHostFunctionInstaller private constructor(
    private val host: EmbedderHost,
    private val context: Context,
    private val wasiModuleName: String?,
) {
    /**
     * Instantiate the module returned by [Context.eval]. The guest and both sets of host functions
     * share one memory. Set [memorySource] only to override the guest's memory import.
     */
    @JvmOverloads
    public fun instantiate(
        module: Value,
        moduleName: String = ENV_MODULE_NAME,
        memorySource: MemorySource? = null,
    ): GraalvmEmscriptenEnvironment = instantiateEmscripten(
        context = context,
        module = module,
        host = host,
        envModuleName = moduleName,
        wasiModuleName = wasiModuleName,
        memorySource = memorySource,
    )

    @WasiEmscriptenHostDsl
    public class Builder(
        public val wasmContext: Context,
    ) {
        /**
         * Implementation of a host object that provides access from the WebAssembly to external host resources.
         */
        @set:JvmSynthetic
        public var host: EmbedderHost? = null

        /**
         * Sets implementation of a host object that provides access from the WebAssembly to external host resources.
         */
        public fun setHost(host: EmbedderHost?): Builder = apply {
            this.host = host
        }

        /** Set to null if the guest does not use WASI Preview 1. */
        @set:JvmSynthetic
        public var wasiModuleName: String? = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME

        public fun setWasiModuleName(moduleName: String?): Builder = apply {
            wasiModuleName = moduleName
        }

        public fun build(): GraalvmHostFunctionInstaller {
            val host = host ?: EmbedderHostBuilder().build()
            return GraalvmHostFunctionInstaller(host, wasmContext, wasiModuleName)
        }
    }

    public companion object {
        @JvmSynthetic
        public operator fun invoke(
            wasmContext: Context,
            block: Builder.() -> Unit = {},
        ): GraalvmHostFunctionInstaller {
            return Builder(wasmContext).apply(block).build()
        }
    }
}

internal fun instantiateEmscripten(
    context: Context,
    module: Value,
    host: EmbedderHost,
    envModuleName: String,
    wasiModuleName: String?,
    memorySource: MemorySource?,
    parent: GraalvmEmscriptenEnvironment? = null,
): GraalvmEmscriptenEnvironment {
    val memory = GraalvmWasmHostMemoryAdapter()
    // These callbacks need the guest's exports, which become available after instantiation.
    lateinit var environment: GraalvmEmscriptenEnvironment
    val envFunctions = EmscriptenEnvModuleBuilder(
        host = host,
        memory = memory,
        pthreadRef = { (parent ?: environment).pthreadManager },
        emscriptenStackRef = { (parent ?: environment).emscriptenRuntime.stack },
    ).build()
    val instance = instantiateWasmModule(
        context = context,
        module = module,
        host = host,
        memory = memory,
        memorySource = memorySource,
        wasiModuleName = wasiModuleName,
        envModuleName = envModuleName,
        envFunctions = envFunctions,
    )
    environment = GraalvmEmscriptenEnvironment(
        instance = instance,
        memory = memory,
        envModuleName = envModuleName,
        wasiModuleName = wasiModuleName,
        host = host,
        parent = parent,
    )
    return environment
}
