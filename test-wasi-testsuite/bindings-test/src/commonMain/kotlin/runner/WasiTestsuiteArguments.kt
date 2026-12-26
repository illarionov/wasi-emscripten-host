/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.bindings.test.runner

import at.released.weh.wasi.bindings.test.ext.isWindows
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
public data class WasiTestsuiteArguments(
    val args: List<String> = emptyList(),
    val root: String? = null,
    val env: Map<String, String> = emptyMap(),

    @SerialName("exit_code")
    val exitCode: Int = 0,
    val stderr: String? = null,
    val stdout: String? = null,
)

internal fun WasiTestsuiteArguments.withPlatformDefaults(): WasiTestsuiteArguments {
    // Only guests with a preopened root need filesystem flags. Other tests can require an empty environment.
    if (root == null || !isWindows) {
        return this
    }

    // Windows cannot atomically replace an existing directory. Let the suite verify the failure path.
    return copy(env = mapOf("NO_RENAME_DIR_TO_EMPTY_DIR" to "1") + env)
}
