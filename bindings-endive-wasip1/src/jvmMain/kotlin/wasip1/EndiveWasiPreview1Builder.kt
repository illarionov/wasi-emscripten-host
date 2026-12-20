/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.endive.wasip1

import at.released.weh.bindings.endive.host.module.wasi.createWasiPreview1HostFunctions
import at.released.weh.bindings.endive.memory.DefaultEndiveMemoryProvider
import at.released.weh.bindings.endive.memory.EndiveMemoryProvider
import at.released.weh.bindings.endive.memory.endiveWasiMemoryReaderProvider
import at.released.weh.bindings.endive.memory.endiveWasiMemoryWriterProvider
import at.released.weh.common.api.WasiEmscriptenHostDsl
import at.released.weh.host.EmbedderHost
import at.released.weh.host.EmbedderHostBuilder
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import run.endive.runtime.HostFunction

/**
 * WASI Preview 1 host function installer.
 *
 * Sets up WebAssembly host imports that provide WASI Preview 1 implementations.
 *
 * Usage example:
 *
 * ```kotlin
 * // Prepare WASI host imports
 * val wasiImports: List<HostFunction> = EndiveWasiPreview1Builder {
 *     host = embedderHost
 * }.build()
 *
 * val hostImports = ImportValues.builder().withFunctions(wasiImports).build()
 *
 * // Instantiate the WebAssembly module
 * val instance = Instance
 *      .builder(wasmModule)
 *      .withImportValues(hostImports)
 *      .withInitialize(true)
 *      .withStart(false)
 *      .build()
 * ```
 */
@WasiEmscriptenHostDsl
public class EndiveWasiPreview1Builder {
    /**
     * Implementation of a host object that provides access from the WebAssembly to external host resources.
     */
    @set:JvmSynthetic
    public var host: EmbedderHost? = null

    /**
     * Sets memory provider used for all operations. For multi-memory scenarios.
     */
    @set:JvmSynthetic
    public var memoryProvider: EndiveMemoryProvider? = null

    /**
     * Sets the host object that provides access from the WebAssembly to external host resources.
     */
    public fun setHost(host: EmbedderHost?): EndiveWasiPreview1Builder = apply {
        this.host = host
    }

    /**
     * Sets memory provider used for all operations. For multi-memory scenarios.
     */
    public fun setMemoryProvider(memoryProvider: EndiveMemoryProvider): EndiveWasiPreview1Builder = apply {
        this.memoryProvider = memoryProvider
    }

    @JvmOverloads
    public fun build(
        moduleName: String = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
    ): List<@JvmSuppressWildcards HostFunction> {
        val host = host ?: EmbedderHostBuilder().build()
        val memoryProvider = memoryProvider ?: DefaultEndiveMemoryProvider
        val wasiMemoryReaderProvider = endiveWasiMemoryReaderProvider(memoryProvider, host.fileSystem)
        val wasiMemoryWriterProvider = endiveWasiMemoryWriterProvider(memoryProvider, host.fileSystem)

        return createWasiPreview1HostFunctions(
            host = host,
            memoryProvider = memoryProvider,
            wasiMemoryReaderProvider = wasiMemoryReaderProvider,
            wasiMemoryWriterProvider = wasiMemoryWriterProvider,
            moduleName = moduleName,
        ) + createCustomEndiveFunctions(moduleName)
    }

    public companion object {
        @JvmSynthetic
        public operator fun invoke(
            block: EndiveWasiPreview1Builder.() -> Unit = {},
        ): EndiveWasiPreview1Builder {
            return EndiveWasiPreview1Builder().apply(block)
        }
    }
}
