/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.wasip1

import at.released.weh.bindings.graalvm255.GraalvmHostModule
import at.released.weh.bindings.graalvm255.memory.GraalvmWasmHostMemoryAdapter
import at.released.weh.bindings.graalvm255.memory.MemorySource
import at.released.weh.bindings.graalvm255.memory.instantiateWasmModule
import at.released.weh.common.api.WasiEmscriptenHostDsl
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value

/** Instantiates a compiled GraalWasm module with WASI Preview 1 imports. */
@WasiEmscriptenHostDsl
public class GraalvmWasiPreview1Builder(
    /** The caller owns the host and closes it after all instances have finished. */
    public val host: EmbedderHost,
) {
    private val modules = mutableMapOf<String, GraalvmHostModule>()

    /** By default, allocate imported memory with the limits declared by the guest. */
    @set:JvmSynthetic
    public var memorySource: MemorySource? = null

    /** Adds host functions under the module name used by the guest's imports. */
    public fun imports(moduleName: String, builder: GraalvmHostModule.Builder): GraalvmWasiPreview1Builder =
        imports(moduleName, GraalvmHostModule.create(builder))

    public fun imports(moduleName: String, module: GraalvmHostModule): GraalvmWasiPreview1Builder = apply {
        require(moduleName !in modules) { "Duplicate host module '$moduleName'" }
        modules[moduleName] = module
    }

    public fun setMemorySource(memorySource: MemorySource?): GraalvmWasiPreview1Builder = apply {
        this.memorySource = memorySource
    }

    /**
     * Pass the module returned by Context.eval(source). Each call creates an independent instance
     * with its own imports. Access its exported functions through instance.getMember("exports").
     */
    @JvmOverloads
    public fun instantiate(
        context: Context,
        module: Value,
        moduleName: String = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
    ): Value {
        val memory = GraalvmWasmHostMemoryAdapter()
        return instantiateWasmModule(
            context = context,
            module = module,
            memory = memory,
            memorySource = memorySource,
            host = host,
            wasiModuleName = moduleName,
            modules = modules,
        )
    }

    public companion object {
        @JvmSynthetic
        public operator fun invoke(
            host: EmbedderHost,
            block: GraalvmWasiPreview1Builder.() -> Unit,
        ): GraalvmWasiPreview1Builder = GraalvmWasiPreview1Builder(host).apply(block)
    }
}
