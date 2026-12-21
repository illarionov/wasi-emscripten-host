/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.wasip1

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isInstanceOf
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.dsl.functionImport
import io.github.charlietap.chasm.embedding.shapes.ExportDefinition
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.host.ModuleIndex
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.runtime.type.ExternalType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.NumberType.I32
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.ValueType
import kotlin.test.AfterTest
import kotlin.test.Test

internal class ChasmWasiPreview1BuilderTest {
    private val store: Store = store()
    private val host = EmbedderHost { }
    private val builder = ChasmWasiPreview1Builder(store) {
        host = this@ChasmWasiPreview1BuilderTest.host
    }
    private val i32 = ValueType.Number(I32)
    private val argsGet = FunctionType(ResultType(listOf(i32, i32)), ResultType(listOf(i32)))
    private val procExit = FunctionType(ResultType(listOf(i32)), ResultType(emptyList()))

    @AfterTest
    fun tearDown() {
        dropStore(store)
        host.close()
    }

    @Test
    fun returnsRequiredImportsInModuleOrder() {
        val info = moduleInfo("proc_exit" to procExit, "args_get" to argsGet, "proc_exit" to procExit)

        val imports = builder.buildRequired(info)

        assertThat(imports.map { it.entityName }).containsExactly("proc_exit", "args_get")
    }

    @Test
    fun keepsApplicationImportsAndIgnoresOtherNamespaces() {
        val customArgsGet = functionImport(store) {
            moduleName = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME
            entityName = "args_get"
            type(argsGet)
            reference { _, results -> results.writeI32(0, 0) }
        }
        val unrelatedExit = customArgsGet.copy(moduleName = "env", entityName = "proc_exit")
        val info = moduleInfo("args_get" to argsGet, "proc_exit" to procExit)

        val imports = builder.buildRequired(info, providedImports = listOf(customArgsGet, unrelatedExit))

        assertThat(imports.map { it.entityName }).containsExactly("proc_exit")
    }

    @Test
    fun rejectsFunctionExportedAsMemory() {
        val export = ExportDefinition("memory", ModuleIndex.FunctionIndex(0), ExternalType.Function(argsGet))
        val info = moduleInfo("args_get" to argsGet).copy(exports = listOf(export))

        val failure = assertFailure { builder.buildRequired(info) }

        failure.isInstanceOf<IllegalStateException>()
    }

    @Test
    fun rejectsWrongSignature() {
        val info = moduleInfo("args_get" to argsGet, "proc_exit" to argsGet)

        val failure = assertFailure { builder.buildRequired(info) }

        failure.isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun rejectsConflictingImportDefinitions() {
        val info = moduleInfo("proc_exit" to procExit, "proc_exit" to argsGet)

        val failure = assertFailure { builder.buildRequired(info) }

        failure.isInstanceOf<IllegalStateException>()
    }

    private fun moduleInfo(vararg imports: Pair<String, FunctionType>): ModuleInfo = ModuleInfo(
        imports = imports.mapIndexed { index, (name, type) ->
            ImportDefinition(
                moduleName = WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
                entityName = name,
                index = ModuleIndex.FunctionIndex(index),
                type = ExternalType.Function(type),
            )
        },
        exports = emptyList(),
    )
}
