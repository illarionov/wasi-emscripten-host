/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.exports

import at.released.weh.bindings.chasm.ext.asInt
import at.released.weh.bindings.chasm.ext.asLong
import at.released.weh.bindings.chasm.ext.asWasmAddr
import at.released.weh.bindings.chasm.ext.orThrow
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmFunctionBinding
import at.released.weh.wasm.core.WasmPtr
import io.github.charlietap.chasm.embedding.prepareFunction
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.runtime.value.NumberValue

internal class ChasmFunctionBinding(
    store: Store,
    instance: Instance,
    name: String,
) : WasmFunctionBinding {
    private val function = prepareFunction(store, instance, name).orThrow()

    override fun executeVoid(vararg args: Any?) {
        function(args.argsToValues()).orThrow()
    }

    override fun executeForInt(vararg args: Any?): Int =
        function(args.argsToValues()).orThrow().first().asInt()

    override fun executeForLong(vararg args: Any?): Long =
        function(args.argsToValues()).orThrow().first().asLong()

    override fun executeForFloat(vararg args: Any?): Float =
        (function(args.argsToValues()).orThrow().first() as NumberValue.F32).value

    override fun executeForDouble(vararg args: Any?): Double =
        (function(args.argsToValues()).orThrow().first() as NumberValue.F64).value

    @IntWasmPtr
    override fun executeForPtr(vararg args: Any?): WasmPtr =
        function(args.argsToValues()).orThrow().first().asWasmAddr()
}

private fun Array<out Any?>.argsToValues(): List<NumberValue<*>> {
    return if (this.isEmpty()) {
        emptyList()
    } else {
        List(this.size) { idx ->
            when (val arg = this[idx]) {
                is Int -> NumberValue.I32(arg)
                is UInt -> NumberValue.I32(arg.toInt())
                is Long -> NumberValue.I64(arg)
                is ULong -> NumberValue.I64(arg.toLong())
                is Float -> NumberValue.F32(arg)
                is Double -> NumberValue.F64(arg)
                else -> error("Unsupported argument type $arg")
            }
        }
    }
}
