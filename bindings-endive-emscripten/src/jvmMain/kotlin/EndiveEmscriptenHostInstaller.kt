/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.endive

import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller.Builder
import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller.Companion
import at.released.weh.bindings.endive.exports.EndiveEmscriptenMainExports
import at.released.weh.bindings.endive.exports.EndiveEmscriptenStackExports
import at.released.weh.bindings.endive.host.module.emscripten.EmscriptenEnvFunctionsBuilder
import at.released.weh.bindings.endive.memory.EndiveMemoryAdapter
import at.released.weh.bindings.endive.memory.EndiveMemoryProvider
import at.released.weh.bindings.endive.wasip1.EndiveWasiPreview1Builder
import at.released.weh.common.api.WasiEmscriptenHostDsl
import at.released.weh.emcripten.runtime.export.DefaultEmscriptenRuntime
import at.released.weh.emcripten.runtime.export.EmscriptenRuntime
import at.released.weh.emcripten.runtime.export.stack.EmscriptenStack
import at.released.weh.host.EmbedderHost
import at.released.weh.host.EmbedderHostBuilder
import at.released.weh.wasm.core.WasmModules.ENV_MODULE_NAME
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import run.endive.runtime.HostFunction
import run.endive.runtime.Instance

/**
 * Emscripten / WASI Preview 1 host function installer.
 *
 * Sets up WebAssembly host imports that provide the Emscripten env and WASI Preview 1 implementations.
 *
 * To create a new instance, use either [EndiveEmscriptenHostInstaller {}][Companion.invoke] or [Builder].
 *
 * Keep the host open while the instance runs. After instantiation, bind the guest's exports
 * with [EndiveEmscriptenSetupFinalizer.finalize] before calling `initMainThread()`.
 *
 * The example grants unrestricted file access, so use it only with trusted modules.
 *
 * ```kotlin
 * import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller
 * import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller.EndiveEmscriptenSetupFinalizer
 * import at.released.weh.host.EmbedderHost
 * import run.endive.runtime.HostFunction
 * import run.endive.runtime.ImportValues
 * import run.endive.runtime.Instance
 * import run.endive.wasm.Parser
 *
 * fun main() {
 *     // Create Host and run code
 *     EmbedderHost {
 *         fileSystem {
 *             unrestricted = true
 *         }
 *     }.use(::executeCode)
 * }
 *
 * private fun executeCode(embedderHost: EmbedderHost) {
 *     // Prepare WASI and Emscripten host imports
 *     val installer = EndiveEmscriptenHostInstaller {
 *         host = embedderHost
 *     }
 *
 *     val wasiFunctions: List<HostFunction> = installer.setupWasiPreview1HostFunctions()
 *     val emscriptenFinalizer: EndiveEmscriptenSetupFinalizer = installer.setupEmscriptenFunctions()
 *
 *     val hostImports = ImportValues.builder()
 *         .withFunctions(emscriptenFinalizer.emscriptenFunctions + wasiFunctions)
 *         .build()
 *
 *     // Load WebAssembly binary
 *     val wasmModule = Thread.currentThread().contextClassLoader.getResourceAsStream("helloworld.wasm")
 *         .use(Parser::parse)
 *
 *     // Instantiate the WebAssembly module
 *     val instance = Instance
 *         .builder(wasmModule)
 *         .withImportValues(hostImports)
 *         .withInitialize(true)
 *         .withStart(false)
 *         .build()
 *
 *     // Finalize initialization after module instantiation
 *     val emscriptenRuntime = emscriptenFinalizer.finalize(instance)
 *
 *     // Initialize Emscripten runtime environment
 *     emscriptenRuntime.initMainThread()
 *
 *     // Execute code
 *     instance.export("main").apply(
 *         /* argc */ 0,
 *         /* argv */ 0,
 *     )[0]
 * }
 * ```
 */
public class EndiveEmscriptenHostInstaller private constructor(
    private val host: EmbedderHost,
    endiveMemoryProvider: EndiveMemoryProvider?,
) {
    private val memoryProvider = endiveMemoryProvider ?: DefaultEndiveMemoryProvider

    private object DefaultEndiveMemoryProvider : EndiveMemoryProvider {
        override fun get(instance: Instance): EndiveMemoryAdapter = EndiveMemoryAdapter(instance.memory())
    }

    @JvmOverloads
    public fun setupWasiPreview1HostFunctions(
        moduleName: String = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
    ): List<@JvmSuppressWildcards HostFunction> = EndiveWasiPreview1Builder {
        this.host = this@EndiveEmscriptenHostInstaller.host
        this.memoryProvider = this@EndiveEmscriptenHostInstaller.memoryProvider
    }.build(moduleName)

    @JvmOverloads
    public fun setupEmscriptenFunctions(
        moduleName: String = ENV_MODULE_NAME,
    ): EndiveEmscriptenSetupFinalizer {
        return EndiveEmscriptenSetupFinalizer(
            host = host,
            memoryProvider = memoryProvider,
        ).apply {
            setupEmscriptenFunctions(moduleName)
        }
    }

    @WasiEmscriptenHostDsl
    public class Builder {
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
        public fun setHost(host: EmbedderHost?): Builder = apply {
            this.host = host
        }

        /**
         * Sets memory provider used for all operations. For multi-memory scenarios.
         */
        public fun setMemoryProvider(memoryProvider: EndiveMemoryProvider): Builder = apply {
            this.memoryProvider = memoryProvider
        }

        public fun build(): EndiveEmscriptenHostInstaller {
            return EndiveEmscriptenHostInstaller(
                host ?: EmbedderHostBuilder().build(),
                memoryProvider,
            )
        }
    }

    public class EndiveEmscriptenSetupFinalizer internal constructor(
        private val host: EmbedderHost,
        private val memoryProvider: EndiveMemoryProvider,
    ) {
        public var emscriptenFunctions: List<@JvmSuppressWildcards HostFunction> = emptyList()
            private set
        private var _emscriptenStack: EmscriptenStack? = null
        private val emscriptenStack: EmscriptenStack
            get() = _emscriptenStack ?: error("Emscripten instantiation is not finalized")

        internal fun setupEmscriptenFunctions(
            moduleName: String,
        ) {
            emscriptenFunctions = EmscriptenEnvFunctionsBuilder(
                memoryProvider = memoryProvider,
                host = host,
                stackBindingsRef = ::emscriptenStack,
            ).asEndiveHostFunctions(
                moduleName = moduleName,
            )
        }

        public fun finalize(instance: Instance): EmscriptenRuntime {
            val emscriptenRuntime = DefaultEmscriptenRuntime.emscriptenSingleThreadedRuntime(
                mainExports = EndiveEmscriptenMainExports(instance),
                stackExports = EndiveEmscriptenStackExports(instance),
                memory = memoryProvider.get(instance),
                logger = host.rootLogger,
            )
            _emscriptenStack = emscriptenRuntime.stack
            return emscriptenRuntime
        }
    }

    public companion object {
        @JvmSynthetic
        public operator fun invoke(
            block: Builder.() -> Unit = {},
        ): EndiveEmscriptenHostInstaller {
            return Builder().apply(block).build()
        }
    }
}
