/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.wasip1

import at.released.weh.bindings.chasm.dsl.ChasmHostFunctionDsl
import at.released.weh.bindings.chasm.memory.ChasmMemoryProvider
import at.released.weh.bindings.chasm.module.wasi.createRequiredWasiPreview1HostFunctions
import at.released.weh.bindings.chasm.module.wasi.createWasiPreview1HostFunctions
import at.released.weh.bindings.chasm.module.wasi.validateRequiredWasiPreview1HostFunctions
import at.released.weh.host.EmbedderHost
import at.released.weh.host.EmbedderHostBuilder
import at.released.weh.wasm.core.WasmModules
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.embedding.shapes.Store

/**
 * WASI Preview 1 host function installer.
 *
 * Sets up WebAssembly host imports for WASI Preview 1.
 *
 * To create a new instance, use [ChasmWasiPreview1Builder(store)][Companion.invoke].
 *
 * Usage example:
 *
 * ```kotlin
 * // Prepare WASI host imports
 * val wasiImports: List<Import> = ChasmWasiPreview1Builder(store) {
 *     host = embedderHost
 * }.build()
 * ```
 */
public class ChasmWasiPreview1Builder private constructor(
    private val store: Store,
    private val memoryProvider: (Store.() -> Memory)?,
    private val host: EmbedderHost,
) {
    public fun build(
        moduleName: String = WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
    ): List<Import> {
        return createWasiPreview1HostFunctions(
            store = store,
            memoryProvider = ChasmMemoryProvider(store, memoryProvider),
            host = host,
            moduleName = moduleName,
        ) + createCustomWasiPreview1HostFunctions(store, moduleName)
    }

    /**
     * Builds only the WASI Preview 1 imports required by [moduleInfo].
     *
     * Imports already present in [providedImports] take precedence and are not
     * returned. Include them separately when instantiating the module.
     */
    public fun buildRequired(
        moduleInfo: ModuleInfo,
        moduleName: String = WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
        providedImports: Collection<Import> = emptyList(),
    ): List<Import> {
        val requiredImports = moduleInfo.requiredImports(moduleName, providedImports)
        val (customImports, generatedImports) = requiredImports.partition { definition ->
            definition.entityName == PROC_EXIT_FUNCTION_NAME
        }

        validateRequiredWasiPreview1HostFunctions(generatedImports)
        val customFunctionType = validateRequiredCustomWasiPreview1HostFunctions(customImports)

        val allocatedImports = createRequiredWasiPreview1HostFunctions(
            store = store,
            memoryProvider = ChasmMemoryProvider(store, memoryProvider),
            host = host,
            imports = generatedImports,
        ) + createRequiredCustomWasiPreview1HostFunctions(store, customImports, customFunctionType)
        val allocatedByName = allocatedImports.associateBy(Import::entityName)

        return requiredImports.map { definition ->
            checkNotNull(allocatedByName[definition.entityName]) {
                "WASI Preview 1 import was validated but not allocated: " +
                    "`${definition.moduleName}.${definition.entityName}`"
            }
        }
    }

    public companion object {
        public operator fun invoke(
            store: Store,
            block: ChasmHostFunctionDsl.() -> Unit = {},
        ): ChasmWasiPreview1Builder {
            val config = ChasmHostFunctionDsl().apply(block)
            return ChasmWasiPreview1Builder(
                store = store,
                memoryProvider = config.memoryProvider,
                host = config.host ?: EmbedderHostBuilder().build(),
            )
        }
    }
}

private fun ModuleInfo.requiredImports(
    moduleName: String,
    providedImports: Collection<Import>,
): List<ImportDefinition> {
    val providedNames = providedImports.asSequence()
        .filter { import -> import.moduleName == moduleName }
        .mapTo(mutableSetOf(), Import::entityName)
    val requiredByName = linkedMapOf<String, ImportDefinition>()

    imports.forEach { definition ->
        if (definition.moduleName != moduleName) {
            return@forEach
        }

        val existing = requiredByName[definition.entityName]
        check(existing == null || existing.type == definition.type) {
            "Conflicting WASI Preview 1 imports for `${definition.moduleName}.${definition.entityName}`: " +
                "${existing?.type} and ${definition.type}"
        }
        if (existing == null) {
            requiredByName[definition.entityName] = definition
        }
    }

    return requiredByName.values.filterNot { definition -> definition.entityName in providedNames }
}
