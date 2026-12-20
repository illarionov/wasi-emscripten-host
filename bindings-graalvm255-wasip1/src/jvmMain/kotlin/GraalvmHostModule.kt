/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import at.released.weh.common.api.WasiEmscriptenHostDsl
import at.released.weh.wasm.core.memory.Memory
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable
import org.graalvm.polyglot.proxy.ProxyObject

/** A group of imports that can be reused across instances. */
public class GraalvmHostModule private constructor(
    internal val resolve: (Context, String, Memory) -> Any?,
) {
    /** Supply members of an existing Polyglot proxy. */
    public constructor(proxy: ProxyObject) : this({ _, name, _ ->
        if (proxy.hasMember(name)) proxy.getMember(name) else null
    })

    /** Supply exports of another WebAssembly instance in the same context. */
    public constructor(exports: Value) : this({ context, name, _ ->
        require(exports.context == context) { "Imported exports must belong to the guest's context" }
        exports.getMember(name)
    })

    public fun interface Builder {
        public fun Functions.configure()
    }

    @WasiEmscriptenHostDsl
    public class Functions internal constructor() {
        internal val factories = mutableMapOf<String, FunctionFactory>()

        /** Registers a factory for one import. Repeated imports share the function within an instance. */
        public fun function(name: String, factory: FunctionFactory) {
            require(name !in factories) { "Duplicate host function '$name'" }
            factories[name] = factory
        }
    }

    public fun interface FunctionFactory {
        /**
         * Called once for each instance that imports this function, including worker instances.
         * Capture [memory] here and access its contents only when the guest calls the function.
         */
        public fun create(memory: Memory): ProxyExecutable
    }

    public companion object {
        /** Build a reusable module without creating any guest-specific functions yet. */
        @JvmStatic
        public fun create(builder: Builder): GraalvmHostModule {
            val functions = Functions()
            with(builder) { functions.configure() }
            val factories = functions.factories.toMap()
            return GraalvmHostModule { _, name, memory -> factories[name]?.create(memory) }
        }
    }
}
