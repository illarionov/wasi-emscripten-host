/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.ext

import at.released.weh.bindings.chasm.exception.ChasmErrorException
import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import io.github.charlietap.chasm.embedding.error.ChasmError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult

@InternalWasiEmscriptenHostApi
public fun <S, E : ChasmError> ChasmResult<S, E>.orThrow(): S = when (this) {
    is ChasmResult.Success -> result
    is ChasmResult.Error -> throw ChasmErrorException(error, error.error)
}
