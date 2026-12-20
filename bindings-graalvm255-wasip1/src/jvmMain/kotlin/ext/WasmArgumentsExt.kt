/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("NOTHING_TO_INLINE")

package at.released.weh.bindings.graalvm255.ext

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import org.graalvm.polyglot.Value

@InternalWasiEmscriptenHostApi
@IntWasmPtr
public inline fun Value.asWasmAddr(): WasmPtr = asInt()

@InternalWasiEmscriptenHostApi
public inline fun Array<out Value>.getArgAsByte(idx: Int): Byte = this[idx].asInt().toByte()

@InternalWasiEmscriptenHostApi
public inline fun Array<out Value>.getArgAsShort(idx: Int): Short = this[idx].asInt().toShort()

@InternalWasiEmscriptenHostApi
public inline fun Array<out Value>.getArgAsInt(idx: Int): Int = this[idx].asInt()

@InternalWasiEmscriptenHostApi
public inline fun Array<out Value>.getArgAsLong(idx: Int): Long = this[idx].asLong()

@IntWasmPtr
@InternalWasiEmscriptenHostApi
public inline fun Array<out Value>.getArgAsWasmPtr(idx: Int): WasmPtr = this[idx].asInt()
