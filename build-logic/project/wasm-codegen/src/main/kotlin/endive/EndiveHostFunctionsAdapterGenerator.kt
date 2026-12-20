/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.endive

import at.released.weh.gradle.wasm.codegen.util.classname.SUPPRESS_CLASS_NAME
import at.released.weh.gradle.wasm.codegen.util.classname.WehHostClassname
import at.released.weh.gradle.wasm.codegen.util.classname.WehWasiPreview1ClassName
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiFunc
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiType
import com.squareup.kotlinpoet.AnnotationSpec
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier.PRIVATE
import com.squareup.kotlinpoet.LONG_ARRAY
import com.squareup.kotlinpoet.PropertySpec
import com.squareup.kotlinpoet.TypeSpec
import java.io.File

internal class EndiveHostFunctionsAdapterGenerator(
    private val names: EndiveAdapterNames,
    private val wasiTypenames: Map<String, WasiType>,
    private val wasiFunctions: List<WasiFunc>,
    private val outputDirectory: File,
    private val factoryFunctionName: String = "createWasiPreview1HostFunctions",
) {
    fun generate() {
        val spec = FileSpec.builder(names.functions)
            .addFunction(
                EndiveFactoryFunctionGenerator(
                    wasiTypenames = wasiTypenames,
                    wasiFunctions = wasiFunctions,
                    names = names,
                    factoryFunctionName = factoryFunctionName,
                ).generate(),
            )
            .addType(generateFunctionsClass())
            .build()
        spec.writeTo(outputDirectory)
    }

    private fun generateFunctionsClass(): TypeSpec = TypeSpec.classBuilder(names.functions).apply {
        addModifiers(PRIVATE)
        addAnnotation(AnnotationSpec.builder(SUPPRESS_CLASS_NAME).addMember("%S", "UNUSED_PARAMETER").build())
        primaryConstructor(
            FunSpec.constructorBuilder()
                .addParameter("host", WehHostClassname.EMBEDDER_HOST)
                .addParameter("memoryProvider", names.memoryProvider)
                .addParameter("wasiMemoryReaderProvider", names.readerProvider)
                .addParameter("wasiMemoryWriterProvider", names.writerProvider)
                .build(),
        )
        addProperty(
            PropertySpec.builder("memoryProvider", names.memoryProvider, PRIVATE)
                .initializer("memoryProvider")
                .build(),
        )
        addProperty(
            PropertySpec
                .builder("wasiMemoryReaderProvider", names.readerProvider, PRIVATE)
                .initializer("wasiMemoryReaderProvider")
                .build(),
        )
        addProperty(
            PropertySpec
                .builder("wasiMemoryWriterProvider", names.writerProvider, PRIVATE)
                .initializer("wasiMemoryWriterProvider")
                .build(),
        )

        val functionHandles = EndiveArgsFunctionHandles(names, wasiTypenames, wasiFunctions).getFunctionHandles()

        functionHandles.forEach { funcHandleSpec ->
            addProperty(funcHandleSpec.handlerProperty.asPropertySpec())
        }
        functionHandles.forEach { funcHandleSpec ->
            addFunction(funcHandleSpec.hostFunctionDeclaration())
        }

        addFunction(
            FunSpec.builder("toListOfReturnValues")
                .addModifiers(PRIVATE)
                .receiver(WehWasiPreview1ClassName.ERRNO)
                .returns(LONG_ARRAY)
                .addCode("""return LongArray(1) { this.code.toLong() }""")
                .build(),
        )
    }.build()
}
