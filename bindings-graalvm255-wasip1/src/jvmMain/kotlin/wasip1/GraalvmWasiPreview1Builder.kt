/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.wasip1

import at.released.weh.bindings.graalvm255.memory.GraalvmWasmHostMemoryAdapter
import at.released.weh.bindings.graalvm255.memory.MemorySource
import at.released.weh.bindings.graalvm255.memory.instantiateWasmModule
import at.released.weh.common.api.WasiEmscriptenHostDsl
import at.released.weh.host.EmbedderHost
import at.released.weh.host.EmbedderHostBuilder
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value

/** Instantiates a compiled GraalWasm module with WASI Preview 1 imports. */
@WasiEmscriptenHostDsl
public class GraalvmWasiPreview1Builder {
    @set:JvmSynthetic
    public var host: EmbedderHost? = null

    /** By default, allocate imported memory with the limits declared by the guest. */
    @set:JvmSynthetic
    public var memorySource: MemorySource? = null

    public fun setHost(host: EmbedderHost?): GraalvmWasiPreview1Builder = apply {
        this.host = host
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
        val host = host ?: EmbedderHostBuilder().build()
        return instantiateWasmModule(
            context = context,
            module = module,
            memory = memory,
            memorySource = memorySource,
            host = host,
            wasiModuleName = moduleName,
        )
    }

    public companion object {
        @JvmSynthetic
        public operator fun invoke(
            block: GraalvmWasiPreview1Builder.() -> Unit = {},
        ): GraalvmWasiPreview1Builder = GraalvmWasiPreview1Builder().apply(block)
    }
}
