/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasi.testsuite.codegen.generator

import com.squareup.kotlinpoet.ClassName

public enum class WasmRuntimeBindings(
    val runtimeFactoryClassName: ClassName,
) {
    CHASM(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.chasm.base",
            "ChasmWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
    CHASM_AOT(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.chasm.base",
            "ChasmAotWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
    CHICORY(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.chicory.base",
            "ChicoryWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
    CHICORY_BYTEARRAY_MEMORY(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.chicory.base",
            "ChicoryWasmTestRuntime",
        ).nestedClass("ByteArrayMemoryFactory"),
    ),
    CHICORY_NATIVE(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.chicory.base",
            "ChicoryNativeWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
    ENDIVE(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.endive.base",
            "EndiveWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
    ENDIVE_BYTEARRAY_MEMORY(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.endive.base",
            "EndiveWasmTestRuntime",
        ).nestedClass("ByteArrayMemoryFactory"),
    ),
    GRAALVM(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.graalvm.base",
            "GraalvmWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
    GRAALVM_NATIVE(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.graalvm.base",
            "GraalvmNativeWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
    KWASM(
        runtimeFactoryClassName = ClassName(
            "at.released.weh.wasi.bindings.test.kwasm.base",
            "KwasmWasmTestRuntime",
        ).nestedClass("Factory"),
    ),
}
