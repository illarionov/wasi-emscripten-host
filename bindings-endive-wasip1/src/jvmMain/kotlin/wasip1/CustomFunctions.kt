/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.endive.wasip1

import at.released.weh.bindings.endive.exception.ProcExitException
import run.endive.runtime.HostFunction
import run.endive.runtime.WasmFunctionHandle
import run.endive.wasm.types.FunctionType
import run.endive.wasm.types.ValType

internal fun createCustomEndiveFunctions(
    moduleName: String,
): List<HostFunction> = listOf(
    HostFunction(
        moduleName,
        "proc_exit",
        FunctionType.of(
            arrayOf(ValType.I32),
            emptyArray<ValType>(),
        ),
        procExit,
    ),
)

private val procExit: WasmFunctionHandle = WasmFunctionHandle { _, args ->
    val exitCode = args[0].toInt()
    throw ProcExitException(exitCode)
}
