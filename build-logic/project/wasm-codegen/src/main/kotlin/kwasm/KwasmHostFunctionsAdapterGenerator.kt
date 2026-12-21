/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.kwasm

import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlerProperty
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.NO_MEMORY_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.WASI_MEMORY_READER_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.util.WasiFunctionHandlersExt.WASI_MEMORY_WRITER_FUNCTIONS
import at.released.weh.gradle.wasm.codegen.witx.helper.BaseFunctionType
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver
import at.released.weh.gradle.wasm.codegen.witx.helper.WasiBaseTypeResolver.WasiBaseWasmType
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiFunc
import at.released.weh.gradle.wasm.codegen.witx.parser.model.WasiType
import java.io.File

internal class KwasmHostFunctionsAdapterGenerator(
    wasiTypenames: Map<String, WasiType>,
    private val wasiFunctions: List<WasiFunc>,
    private val outputDirectory: File,
) {
    private val resolver = WasiBaseTypeResolver(wasiTypenames)

    fun generate() {
        val source = buildString {
            appendLine("package at.released.weh.bindings.kwasm.wasip1")
            appendLine("import io.heapy.kwasm.*")
            appendLine("import io.heapy.kwasm.binary.*")
            appendLine("internal fun WasiImports.register(name: String) {")
            appendLine("    when (name) {")
            wasiFunctions.forEach { appendFunction(it) }
            appendLine("    }")
            appendLine("}")
        }
        outputDirectory.mkdirs()
        outputDirectory.resolve("KwasmWasiFunctions.kt").writeText(source)
    }

    // Construct the handler only when the guest imports this function.
    private fun StringBuilder.appendFunction(func: WasiFunc) {
        val name = func.export
        val signature = BaseFunctionType.fromWasiFunc(func, resolver)
        val params = signature.input.joinToString { "ValType.$it" }
        val results = signature.results.joinToString { "ValType.$it" }
        val arguments = buildList {
            if (name !in NO_MEMORY_FUNCTIONS) {
                add("memory")
            }
            if (name in WASI_MEMORY_READER_FUNCTIONS) {
                add("memory.reader")
            }
            if (name in WASI_MEMORY_WRITER_FUNCTIONS) {
                add("memory.writer")
            }
            resolver.getFuncInputArgs(func).forEachIndexed { index, param ->
                add(param.baseType.argument(index))
            }
        }
        appendLine("        \"$name\" -> {")
        appendLine("            val handler = ${WasiFunctionHandlerProperty(func).className}(host)")
        appendLine("            val type = FuncType(listOf($params), listOf($results))")
        appendLine("            linker.defineCallerAwareFunction(moduleName, name, type) { context, args ->")
        if (name !in NO_MEMORY_FUNCTIONS) {
            appendLine("                val memory = memory(context.caller)")
        }
        appendLine("                val errno = handler.execute(${arguments.joinToString()})")
        appendLine("                listOf(Value.I32(errno.code))")
        appendLine("            }")
        appendLine("        }")
    }

    private fun WasiBaseWasmType.argument(index: Int): String = when (this) {
        WasiBaseWasmType.S8, WasiBaseWasmType.U8 -> "args[$index].asI32().toByte()"
        WasiBaseWasmType.S16, WasiBaseWasmType.U16 -> "args[$index].asI32().toShort()"
        WasiBaseWasmType.S64, WasiBaseWasmType.U64 -> "args[$index].asI64()"
        else -> "args[$index].asI32()"
    }
}
