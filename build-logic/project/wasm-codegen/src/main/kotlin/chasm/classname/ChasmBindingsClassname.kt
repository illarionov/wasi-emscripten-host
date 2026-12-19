/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.gradle.wasm.codegen.chasm.classname

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.MemberName

object ChasmBindingsClassname {
    const val PACKAGE = "at.released.weh.bindings.chasm.module.wasi"
    val CHASM_FUNCTIONS_CLASS_NAME = ClassName(PACKAGE, "ChasmWasiPreview1Functions")
    val AS_WASM_ADDR = MemberName("at.released.weh.bindings.chasm.ext", "asWasmAddr")
    val MEMORY_PROVIDER = ClassName("at.released.weh.bindings.chasm.memory", "ChasmMemoryProvider")
}
