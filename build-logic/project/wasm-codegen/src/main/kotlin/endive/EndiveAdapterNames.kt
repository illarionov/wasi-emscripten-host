/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.endive

import at.released.weh.gradle.wasm.codegen.util.classname.WehWasiPreview1ClassName
import at.released.weh.gradle.wasm.codegen.util.classname.WehWasmCoreClassName.Memory.MEMORY_CLASS_NAME
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.MemberName
import com.squareup.kotlinpoet.MemberName.Companion.member
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.asClassName

internal class EndiveAdapterNames(runtime: AdapterRuntime) {
    private val runtimePackage = "${runtime.packageName}.runtime"
    private val typesPackage = "${runtime.packageName}.wasm.types"
    private val bindingsPackage = "at.released.weh.bindings.${runtime.id}"
    val hostFunction = ClassName(runtimePackage, "HostFunction")
    val instance = ClassName(runtimePackage, "Instance")
    val valType = ClassName(typesPackage, "ValType")
    val i32 = valType.member("I32")
    val i64 = valType.member("I64")
    val functionTypeOf = MemberName(ClassName(typesPackage, "FunctionType"), "of")
    val functions = ClassName("$bindingsPackage.host.module.wasi", "${runtime.prefix}WasiPreview1Functions")
    val memoryProvider = ClassName("$bindingsPackage.memory", "${runtime.prefix}MemoryProvider")
    val asWasmAddr = MemberName("$bindingsPackage.ext", "asWasmAddr")
    val readerProvider = Function1::class.asClassName().parameterizedBy(
        MEMORY_CLASS_NAME,
        WehWasiPreview1ClassName.WASI_MEMORY_READER,
    )
    val writerProvider = Function1::class.asClassName().parameterizedBy(
        MEMORY_CLASS_NAME,
        WehWasiPreview1ClassName.WASI_MEMORY_WRITER,
    )
}
