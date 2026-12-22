/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasi.testsuite.codegen.generator

import com.squareup.kotlinpoet.ClassName

enum class WasmRuntimeBindings(
    val runtimeFactoryClassName: ClassName,
) {
    CHASM("chasm", "ChasmWasmTestRuntime"),
    CHASM_AOT("chasm", "ChasmAotWasmTestRuntime"),
    CHICORY("chicory", "ChicoryWasmTestRuntime"),
    CHICORY_BYTEARRAY_MEMORY("chicory", "ChicoryWasmTestRuntime", "ByteArrayMemoryFactory"),
    CHICORY_NATIVE("chicory", "ChicoryNativeWasmTestRuntime"),
    ENDIVE("endive", "EndiveWasmTestRuntime"),
    ENDIVE_BYTEARRAY_MEMORY("endive", "EndiveWasmTestRuntime", "ByteArrayMemoryFactory"),
    GRAALVM("graalvm", "GraalvmWasmTestRuntime"),
    GRAALVM_NATIVE("graalvm", "GraalvmNativeWasmTestRuntime"),
    KWASM("kwasm", "KwasmWasmTestRuntime"),

    ;

    constructor(
        packageSuffix: String,
        name: String,
        factoryName: String = "Factory",
    ) : this(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.runtime.$packageSuffix",
            name,
        ).nestedClass(factoryName),
    )
}
