/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.memory

import org.graalvm.polyglot.Value

/**
 * Supplies a guest's memory import. Use [NewMemory] to allocate memory with custom limits
 * or [ExistingMemory] to share a memory exported by another instance in the same context.
 */
public sealed interface MemorySource {
    public class NewMemory(public val spec: MemorySpec) : MemorySource

    public class ExistingMemory(public val memory: Value) : MemorySource
}
