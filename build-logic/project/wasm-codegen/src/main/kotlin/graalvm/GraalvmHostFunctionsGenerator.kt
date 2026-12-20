/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.graalvm

import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlerProperty
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.NO_MEMORY_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.WASI_MEMORY_READER_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.WASI_MEMORY_WRITER_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.HANDLE
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.POINTER
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.S16
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.S32
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.S64
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.S8
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.U16
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.U32
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.U64
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.U8
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiFunc
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiType
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier.INTERNAL
import com.squareup.kotlinpoet.MemberName
import com.squareup.kotlinpoet.STRING
import java.io.File

internal class GraalvmHostFunctionsGenerator(
    wasiTypenames: Map<String, WasiType>,
    private val wasiFunctions: List<WasiFunc>,
    private val outputDirectory: File,
) {
    private val baseTypeResolver = WasiBaseTypeResolver(wasiTypenames)

    fun generate() {
        val functions = FunSpec.builder("createFunction")
            .addModifiers(INTERNAL)
            .receiver(ClassName("$PACKAGE_NAME.wasip1", "WasiFunctionFactory"))
            .addParameter("name", STRING)
            .returns(PROXY_EXECUTABLE.copy(nullable = true))
            .beginControlFlow("return when (name)")
            .addStatement("%S -> ProcExit", "proc_exit")
            .apply { wasiFunctions.forEach { addFunctionImport(it) } }
            .addStatement("else -> null")
            .endControlFlow()
            .build()

        FileSpec.builder("$PACKAGE_NAME.wasip1", "WasiFunctions")
            .addFunction(functions)
            .build()
            .writeTo(outputDirectory)
    }

    private fun FunSpec.Builder.addFunctionImport(func: WasiFunc) {
        val handle = WasiFunctionHandlerProperty(func)
        beginControlFlow("%S ->", func.export)
        addStatement("val %N = %L", handle.propertyName, handle.initializer)
        if (func.export in WASI_MEMORY_READER_FUNCTIONS) {
            addStatement("val reader = this.reader")
        }
        if (func.export in WASI_MEMORY_WRITER_FUNCTIONS) {
            addStatement("val writer = this.writer")
        }
        addCode("%T { args ->\n⇥", PROXY_EXECUTABLE)
        addCode("%N.execute(\n⇥", handle.propertyName)
        if (func.export !in NO_MEMORY_FUNCTIONS) {
            addCode("memory,\n")
        }
        if (func.export in WASI_MEMORY_READER_FUNCTIONS) {
            addCode("reader,\n")
        }
        if (func.export in WASI_MEMORY_WRITER_FUNCTIONS) {
            addCode("writer,\n")
        }
        baseTypeResolver.getFuncInputArgs(func).forEachIndexed { index, (type, name) ->
            val conversion = when (type) {
                POINTER -> "getArgAsWasmPtr"
                S8, U8 -> "getArgAsByte"
                S16, U16 -> "getArgAsShort"
                S32, U32, HANDLE -> "getArgAsInt"
                S64, U64 -> "getArgAsLong"
            }
            addCode("args.%M(%L), /* %L */\n", MemberName("$PACKAGE_NAME.ext", conversion), index, name)
        }
        addCode("⇤).code\n⇤}\n")
        endControlFlow()
    }

    private companion object {
        const val PACKAGE_NAME = "at.released.weh.bindings.graalvm255"
        val PROXY_EXECUTABLE = ClassName("org.graalvm.polyglot.proxy", "ProxyExecutable")
    }
}
