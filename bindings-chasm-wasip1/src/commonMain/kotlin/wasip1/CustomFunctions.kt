/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.wasip1

import at.released.weh.wasm.core.WasmModules
import io.github.charlietap.chasm.embedding.dsl.functionImport
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.host.HostFunctionException
import io.github.charlietap.chasm.host.readI32

internal fun createCustomWasiPreview1HostFunctions(
    store: Store,
    moduleName: String = WasmModules.WASI_SNAPSHOT_PREVIEW1_MODULE_NAME,
): List<Import> = listOf(
    functionImport(store) {
        this.moduleName = moduleName
        entityName = "proc_exit"
        type { params { i32() } }
        reference { args, _ ->
            val exitCode = args.readI32(0)
            throw HostFunctionException(exitCode.toString())
        }
    },
)
