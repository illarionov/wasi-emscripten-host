/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.endive

import at.released.weh.gradle.wasm.codegen.util.classname.WehHostClassname
import at.released.weh.gradle.wasm.codegen.util.toCamelCasePropertyName
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType.BaseWebAssemblyType
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType.BaseWebAssemblyType.I32
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType.BaseWebAssemblyType.I64
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType.Companion.getBaseFunctionTypes
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType.ListOfBaseWebAssemblyTypes.getListInstances
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType.ListOfBaseWebAssemblyTypes.listPropertyName
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver
import at.released.weh.gradle.wasm.codegen.witx.parser.model.Identifier
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiFunc
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiType
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier.INTERNAL
import com.squareup.kotlinpoet.LIST
import com.squareup.kotlinpoet.MemberName
import com.squareup.kotlinpoet.ParameterSpec
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.STRING

internal class EndiveFactoryFunctionGenerator(
    private val names: EndiveAdapterNames,
    wasiTypenames: Map<Identifier, WasiType>,
    private val wasiFunctions: List<WasiFunc>,
    private val factoryFunctionName: String = "createWasiPreview1HostFunctions",
) {
    private val baseTypeResolver = WasiBaseTypeResolver(wasiTypenames)

    fun generate(): FunSpec = FunSpec.builder(factoryFunctionName).apply {
        addModifiers(INTERNAL)
        addParameter("host", WehHostClassname.EMBEDDER_HOST)
        addParameter("memoryProvider", names.memoryProvider)
        addParameter("wasiMemoryReaderProvider", names.readerProvider)
        addParameter("wasiMemoryWriterProvider", names.writerProvider)
        addParameter(
            ParameterSpec.builder("moduleName", STRING).defaultValue("%S", "wasi_snapshot_preview1").build(),
        )
        returns(LIST.parameterizedBy(names.hostFunction))

        getListInstances(wasiFunctions, baseTypeResolver).forEach { listOfArgs: List<BaseWebAssemblyType> ->
            val propertyName = listOfArgs.listPropertyName()
            addCode(
                format = listOfArgs.joinToString(
                    prefix = "val %N: List<%T> = listOf(",
                    postfix = ")\n",
                    separator = ", ",
                ) { "%M" },
                args = (
                        listOf(propertyName, names.valType) +
                                listOfArgs.map { it.valueType }
                        ).toTypedArray(),
            )
        }

        addCode(
            "val functions = %T(host, memoryProvider, wasiMemoryReaderProvider, wasiMemoryWriterProvider)\n",
            names.functions,
        )

        getBaseFunctionTypes(wasiFunctions, baseTypeResolver).forEach { functionType ->
            addCode(
                "val %N = %M(%N, %N)\n",
                functionType.propertyName,
                names.functionTypeOf,
                functionType.input.listPropertyName(),
                functionType.results.listPropertyName(),
            )
        }

        addCode("return listOf(⇥⇥\n")
        wasiFunctions.forEach { wasiFunc: WasiFunc ->
            val baseType = BaseFunctionType.fromWasiFunc(wasiFunc, baseTypeResolver)
            val wasiNameCamelCase = wasiFunc.export.toCamelCasePropertyName()

            addCode(
                "%T(moduleName, %S, %N, functions::%N),\n",
                names.hostFunction,
                wasiFunc.export,
                baseType.propertyName,
                wasiNameCamelCase,
            )
        }
        addCode("⇤⇤)")
    }.build()

    private val BaseWebAssemblyType.valueType: MemberName
        get() = when (this) {
            I32 -> names.i32
            I64 -> names.i64
        }
}
