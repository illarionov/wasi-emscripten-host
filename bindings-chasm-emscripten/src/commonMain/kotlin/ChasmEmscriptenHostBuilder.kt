/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm

import at.released.weh.bindings.chasm.dsl.ChasmHostFunctionDsl
import at.released.weh.bindings.chasm.exports.ChasmEmscriptenMainExports
import at.released.weh.bindings.chasm.exports.ChasmEmscriptenStackExports
import at.released.weh.bindings.chasm.ext.selectRequiredImports
import at.released.weh.bindings.chasm.memory.ChasmMemoryProvider
import at.released.weh.bindings.chasm.module.emscripten.createEmscriptenHostFunctions
import at.released.weh.bindings.chasm.wasip1.ChasmWasiPreview1Builder
import at.released.weh.common.api.Logger
import at.released.weh.emcripten.runtime.export.DefaultEmscriptenRuntime
import at.released.weh.emcripten.runtime.export.EmscriptenRuntime
import at.released.weh.emcripten.runtime.export.stack.EmscriptenStack
import at.released.weh.host.EmbedderHost
import at.released.weh.host.EmbedderHostBuilder
import at.released.weh.wasm.core.WasmModules.ENV_MODULE_NAME
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.Instance as ChasmInstance

/**
 * Emscripten / WASI Preview 1 host function installer.
 *
 * Sets up WebAssembly host imports that provide the Emscripten env and WASI Preview 1 implementations.
 *
 * To create a new instance, use [ChasmEmscriptenHostBuilder(store)][Companion.invoke].
 *
 * Usage example:
 *
 * ```kotlin
 * fun main() {
 *     // Create the host and run the code.
 *     EmbedderHost {
 *         fileSystem {
 *             // This example gives the guest unrestricted access to the host file system.
 *             unrestricted = true
 *         }
 *     }.use { embedderHost ->
 *         val store = store()
 *         try {
 *             executeCode(embedderHost, store)
 *         } finally {
 *             // Release the store and its WebAssembly memory, even if execution fails.
 *             dropStore(store)
 *         }
 *     }
 * }
 *
 * private fun executeCode(embedderHost: EmbedderHost, store: Store) {
 *     // Load and decode the WebAssembly binary from the application resources.
 *     val wasmBinary = checkNotNull(Thread.currentThread().contextClassLoader.getResource("helloworld.wasm"))
 *         .readBytes()
 *     val module = module(wasmBinary).expect("Cannot decode WebAssembly binary")
 *     val info = moduleInfo(module)
 *
 *     // Use the same module information for WASI and Emscripten to select the same memory.
 *     val builder = ChasmEmscriptenHostBuilder(store) {
 *         host = embedderHost
 *     }
 *     val wasiImports = builder.setupWasiPreview1HostFunctions(info)
 *     val installer = builder.setupEmscriptenFunctions(info)
 *     val hostImports = installer.emscriptenFunctions + wasiImports
 *
 *     // Instantiate the WebAssembly module with both sets of imports.
 *     val instance = instance(store, module, hostImports).expect("Cannot instantiate WebAssembly module")
 *
 *     // Finalize the Emscripten setup once the module's exports are available.
 *     val emscriptenRuntime = installer.finalize(instance)
 *
 *     // Initialize the Emscripten runtime on the main thread.
 *     emscriptenRuntime.initMainThread()
 *
 *     // Execute the program's main(argc, argv) function without command-line arguments.
 *     invoke(
 *         store = store,
 *         instance = instance,
 *         name = "main",
 *         args = listOf(
 *             I32(0), // argc is the number of arguments.
 *             I32(0), // argv is a null pointer because there is no argument array.
 *         ),
 *     ).expect("main failed")
 * }
 * ```
 */
public class ChasmEmscriptenHostBuilder private constructor(
    private val store: Store,
    private val memoryProvider: (Store.() -> Memory)?,
    private val host: EmbedderHost,
) {
    public fun setupWasiPreview1HostFunctions(
        moduleName: String = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
    ): List<Import> = wasiBuilder().build(moduleName)

    /**
     * Builds the WASI imports requested by [moduleInfo] and missing from [providedImports].
     * Pass both sets of imports when instantiating the module.
     */
    public fun setupWasiPreview1HostFunctions(
        moduleInfo: ModuleInfo,
        moduleName: String = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
        providedImports: Collection<Import> = emptyList(),
    ): List<Import> = wasiBuilder().buildRequired(moduleInfo, moduleName, providedImports)

    public fun setupEmscriptenFunctions(
        moduleName: String = ENV_MODULE_NAME,
    ): ChasmEmscriptenSetupFinalizer = createFinalizer(moduleName, null, emptyList())

    /**
     * Builds the Emscripten imports requested by [moduleInfo] and missing from [providedImports].
     * Pass both sets of imports when instantiating the module.
     */
    public fun setupEmscriptenFunctions(
        moduleInfo: ModuleInfo,
        moduleName: String = ENV_MODULE_NAME,
        providedImports: Collection<Import> = emptyList(),
    ): ChasmEmscriptenSetupFinalizer = createFinalizer(
        moduleName = moduleName,
        moduleInfo = moduleInfo,
        providedImports = providedImports,
    )

    private fun wasiBuilder(): ChasmWasiPreview1Builder = ChasmWasiPreview1Builder(store) {
        this.host = this@ChasmEmscriptenHostBuilder.host
        this.memoryProvider = this@ChasmEmscriptenHostBuilder.memoryProvider
    }

    private fun createFinalizer(
        moduleName: String,
        moduleInfo: ModuleInfo?,
        providedImports: Collection<Import>,
    ): ChasmEmscriptenSetupFinalizer {
        val requiredImports = moduleInfo?.selectRequiredImports(moduleName, providedImports)
        val memory = ChasmMemoryProvider(store, memoryProvider, moduleInfo)
        return ChasmEmscriptenSetupFinalizer(store, memory, host.rootLogger).apply {
            setupEmscriptenFunctions(host, moduleName, requiredImports)
        }
    }

    public class ChasmEmscriptenSetupFinalizer internal constructor(
        private val store: Store,
        private val memoryProvider: ChasmMemoryProvider,
        private val rootLogger: Logger,
    ) {
        public var emscriptenFunctions: List<Import> = emptyList()
            private set

        private var _emscriptenStack: EmscriptenStack? = null
        private val emscriptenStack: EmscriptenStack
            get() = _emscriptenStack ?: error("Emscripten instantiation is not finalized")

        internal fun setupEmscriptenFunctions(
            host: EmbedderHost,
            moduleName: String,
            requiredImports: List<ImportDefinition>?,
        ) {
            emscriptenFunctions = createEmscriptenHostFunctions(
                store = store,
                memoryProvider = memoryProvider,
                host = host,
                emscriptenStackRef = ::emscriptenStack,
                moduleName = moduleName,
                requiredImports = requiredImports,
            )
        }

        public fun finalize(instance: ChasmInstance): EmscriptenRuntime {
            val emscriptenRuntime = DefaultEmscriptenRuntime.emscriptenSingleThreadedRuntime(
                mainExports = ChasmEmscriptenMainExports(store, instance),
                stackExports = ChasmEmscriptenStackExports(store, instance),
                memoryProvider = { memoryProvider.forInstance(instance) },
                logger = rootLogger,
            )
            _emscriptenStack = emscriptenRuntime.stack
            return emscriptenRuntime
        }
    }

    public companion object {
        public operator fun invoke(
            store: Store,
            block: ChasmHostFunctionDsl.() -> Unit = {},
        ): ChasmEmscriptenHostBuilder {
            val config = ChasmHostFunctionDsl().apply(block)
            return ChasmEmscriptenHostBuilder(
                store = store,
                memoryProvider = config.memoryProvider,
                host = config.host ?: EmbedderHostBuilder().build(),
            )
        }
    }
}
