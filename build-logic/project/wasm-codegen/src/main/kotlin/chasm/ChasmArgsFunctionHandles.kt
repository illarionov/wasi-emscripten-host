/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.chasm

import at.released.weh.gradle.wasm.codegen.chasm.classname.ChasmBindingsClassname.AS_WASM_ADDR
import at.released.weh.gradle.wasm.codegen.chasm.classname.ChasmShapesClassname
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlerProperty
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.NO_MEMORY_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.WASI_MEMORY_READER_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.WASI_MEMORY_WRITER_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.util.toCamelCasePropertyName
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.POINTER
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.S16
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.S64
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.S8
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.U16
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.U64
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType.U8
import at.released.weh.gradle.wasm.codegen.witx.parser.model.Identifier
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiFunc
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiType
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FunSpec

internal class ChasmArgsFunctionHandles(
    wasiTypes: Map<Identifier, WasiType>,
    private val wasiFunctions: List<WasiFunc>,
) {
    private val baseTypeResolver = WasiBaseTypeResolver(wasiTypes)

    fun getFunctionHandles(): List<WasiFunctionHandle> {
        return wasiFunctions.map { wasiFunc: WasiFunc ->
            WasiFunctionHandle(
                func = wasiFunc,
                chasmHostFunctionName = wasiFunc.export.toCamelCasePropertyName(),
            )
        }.sortedBy { it.func.export }
    }

    inner class WasiFunctionHandle(
        val func: WasiFunc,
        val chasmHostFunctionName: String,
    ) {
        val handleProperty = WasiFunctionHandlerProperty(func)

        fun chasmHostFunctionDeclaration(): FunSpec {
            val function = CodeBlock.builder().apply {
                add("%T { args, results ->\n", ChasmShapesClassname.HOST_FUNCTION)
                indent()
                if (func.export !in NO_MEMORY_FUNCTIONS) {
                    addStatement("val memory = memoryProvider.forCaller()")
                }
                add("val errno = %N.execute(\n", handleProperty.propertyName)
                indent()
                if (func.export !in NO_MEMORY_FUNCTIONS) {
                    add("memory,\n")
                }
                if (func.export in WASI_MEMORY_READER_FUNCTIONS) {
                    add("memory.wasiReader(host.fileSystem),\n")
                }
                if (func.export in WASI_MEMORY_WRITER_FUNCTIONS) {
                    add("memory.wasiWriter(host.fileSystem),\n")
                }
                baseTypeResolver.getFuncInputArgs(func).forEachIndexed { index, (baseType, _, comment) ->
                    val read = when (baseType) {
                        S64, U64 -> ChasmShapesClassname.READ_I64
                        else -> ChasmShapesClassname.READ_I32
                    }
                    val conversion = when (baseType) {
                        POINTER -> CodeBlock.of(".%M()", AS_WASM_ADDR)
                        S8, U8 -> CodeBlock.of(".toByte()")
                        S16, U16 -> CodeBlock.of(".toShort()")
                        else -> CodeBlock.of("")
                    }
                    add("args.%M(%L)%L, /* %L */\n", read, index, conversion, comment)
                }
                unindent()
                add(")\n")
                addStatement("results.%M(0, errno.code)", ChasmShapesClassname.WRITE_I32)
                unindent()
                add("}")
            }
            return FunSpec.builder(chasmHostFunctionName)
                .returns(ChasmShapesClassname.HOST_FUNCTION)
                .addStatement("val %N = %T(host)", handleProperty.propertyName, handleProperty.className)
                .addCode("return %L\n", function.build())
                .build()
        }
    }
}
