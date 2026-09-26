/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.chasm

import at.released.weh.gradle.wasm.codegen.chasm.classname.ChasmBindingsClassname.CHASM_FUNCTIONS_CLASS_NAME
import at.released.weh.gradle.wasm.codegen.chasm.classname.ChasmBindingsClassname.MEMORY_PROVIDER
import at.released.weh.gradle.wasm.codegen.util.classname.WehHostClassname
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiFunc
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiType
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier.PRIVATE
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeSpec
import java.io.File

internal class ChasmHostFunctionsAdapterGenerator(
    private val wasiTypenames: Map<String, WasiType>,
    private val wasiFunctions: List<WasiFunc>,
    private val outputDirectory: File,
    private val factoryFunctionName: String = "createWasiPreview1HostFunctions",
) {
    fun generate() {
        val spec = FileSpec.builder(CHASM_FUNCTIONS_CLASS_NAME)
            .addFunctions(
                ChasmFactoryFunctionGenerator(
                    wasiTypenames = wasiTypenames,
                    wasiFunctions = wasiFunctions,
                    functionsClassName = CHASM_FUNCTIONS_CLASS_NAME,
                    factoryFunctionName = factoryFunctionName,
                ).generateFunctions(),
            )
            .addType(generateFunctionsClass())
            .build()
        spec.writeTo(outputDirectory)
    }

    private fun generateFunctionsClass(): TypeSpec = TypeSpec.classBuilder(CHASM_FUNCTIONS_CLASS_NAME).apply {
        addModifiers(PRIVATE)
        primaryConstructor(
            FunSpec.constructorBuilder()
                .addParameter("host", WehHostClassname.EMBEDDER_HOST)
                .addParameter("memoryProvider", MEMORY_PROVIDER)
                .build(),
        )
        addProperty(
            PropertySpec.builder("host", WehHostClassname.EMBEDDER_HOST, PRIVATE).initializer("host").build(),
        )
        addProperty(
            PropertySpec.builder("memoryProvider", MEMORY_PROVIDER, PRIVATE).initializer("memoryProvider").build(),
        )
        val functionHandles = ChasmArgsFunctionHandles(wasiTypenames, wasiFunctions).getFunctionHandles()
        functionHandles.forEach { handler ->
            addFunction(handler.chasmHostFunctionDeclaration())
        }
    }.build()
}
