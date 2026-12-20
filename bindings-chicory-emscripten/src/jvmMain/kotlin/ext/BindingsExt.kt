/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.ext

import at.released.weh.bindings.chicory.exports.ChicoryWasmFunctionBinding
import at.released.weh.wasm.core.WasmFunctionBinding
import com.dylibso.chicory.runtime.GlobalInstance
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.wasm.InvalidException
import kotlin.properties.ReadOnlyProperty
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

internal class ChicoryFunctionBindings(
    instance: Instance,
    exportNames: Set<String>,
) {
    private val exports = exportNames.bindExports { name ->
        ChicoryWasmFunctionBinding(instance.exports().function(name))
    }
    val optional: ReadOnlyProperty<Any?, WasmFunctionBinding?> = ReadOnlyProperty { _, property ->
        exports[property.name]
    }
    val required: ReadOnlyProperty<Any?, WasmFunctionBinding> = ReadOnlyProperty { _, property ->
        getValue(property.name)
    }

    operator fun get(name: String): WasmFunctionBinding? = exports[name]

    fun getValue(name: String): WasmFunctionBinding = exports.getOrElse(name) {
        error("Required export `$name` not found")
    }
}

internal class ChicoryIntGlobalsBindings(
    instance: Instance,
    exportNames: Set<String>,
) {
    private val globals = exportNames.bindExports(instance.exports()::global)

    val optional: ReadWriteProperty<Any?, Int?> = object : ReadWriteProperty<Any?, Int?> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Int? =
            globals[property.name]?.getValue()?.toInt()

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int?) {
            checkNotNull(value) { "Cannot set global ${property.name} to null" }
            globals[property.name]?.setValue(value.toLong())
        }
    }

    val required: ReadWriteProperty<Any?, Int> = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Int =
            getGlobal(property.name).getValue().toInt()

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            getGlobal(property.name).setValue(value.toLong())
        }

        private fun getGlobal(name: String): GlobalInstance = globals.getOrElse(name) {
            error("Required global `$name` not found")
        }
    }
}

private inline fun <T> Set<String>.bindExports(lookup: (String) -> T): Map<String, T> = buildMap {
    for (name in this@bindExports) {
        try {
            put(name, lookup(name))
        } catch (@Suppress("SwallowedException") ex: InvalidException) {
            // Emscripten omits some exports depending on compiler flags. Check required ones on first use.
        }
    }
}
