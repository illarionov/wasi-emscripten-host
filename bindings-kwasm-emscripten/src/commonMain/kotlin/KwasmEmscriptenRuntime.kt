/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm

import at.released.weh.wasm.core.memory.Memory
import io.heapy.kwasm.Instance
import io.heapy.kwasm.Value
import io.heapy.kwasm.asI32

/** A single-threaded Emscripten runtime. Call exports only while the store is idle. */
public class KwasmEmscriptenRuntime internal constructor(
    private val instance: Instance,
    memoryProvider: () -> Memory,
) {
    public val stack: KwasmEmscriptenStack = KwasmEmscriptenStack(instance, memoryProvider)

    /** Run once before main. Constructors may call host functions and suspend. */
    public suspend fun initMainThread() {
        stack.initialize()
        instance.invoke("__wasm_call_ctors")
        stack.checkStackCookie()
    }
}

/** Stack exports are optional in optimized builds. */
public class KwasmEmscriptenStack internal constructor(
    private val instance: Instance,
    memoryProvider: () -> Memory,
) {
    private val memory by lazy(memoryProvider)
    private val stackInit = instance.exportedFunction("emscripten_stack_init")
    private val stackEnd = instance.exportedFunction("emscripten_stack_get_end")

    public suspend fun current(): Int = instance.invoke("emscripten_stack_get_current").single().asI32()

    public suspend fun restore(pointer: Int) {
        instance.invoke("_emscripten_stack_restore", listOf(Value.I32(pointer)))
    }

    internal suspend fun initialize() {
        stackInit?.invoke() ?: return
        val address = cookieAddress() ?: return
        memory.writeI32(address, COOKIE_1)
        memory.writeI32(address + Int.SIZE_BYTES, COOKIE_2)
        memory.writeI32(0, NULL_COOKIE)
    }

    public suspend fun checkStackCookie() {
        val address = cookieAddress() ?: return
        check(memory.readI32(address) == COOKIE_1 && memory.readI32(address + Int.SIZE_BYTES) == COOKIE_2) {
            "Stack overflow at 0x${address.toString(16)}"
        }
    }

    private suspend fun cookieAddress(): Int? {
        val end = stackEnd?.invoke()?.single()?.asI32() ?: return null
        check(end % Int.SIZE_BYTES == 0) { "Unaligned Emscripten stack end" }
        // Address zero is reserved for detecting writes through a null pointer.
        return if (end == 0) {
            Int.SIZE_BYTES
        } else {
            end
        }
    }

    private companion object {
        const val COOKIE_1 = 0x0213_5467
        val COOKIE_2 = 0x89BA_CDFE_U.toInt()
        const val NULL_COOKIE = 1_668_509_029
    }
}
