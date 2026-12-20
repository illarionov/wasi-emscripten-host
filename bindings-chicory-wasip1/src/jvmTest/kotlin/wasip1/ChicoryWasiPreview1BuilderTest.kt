/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chicory.wasip1

import assertk.all
import assertk.assertThat
import assertk.assertions.containsAtLeast
import assertk.assertions.containsExactly
import assertk.assertions.prop
import at.released.weh.host.EmbedderHost
import kotlin.test.Test

class ChicoryWasiPreview1BuilderTest {
    @Test
    fun customModuleNameAppliesToGeneratedFunctionsAndProcExit() {
        val moduleName = "custom_wasi"
        EmbedderHost {}.use { host ->
            val builder = ChicoryWasiPreview1Builder { this.host = host }

            val imports = builder.build(moduleName)

            assertThat(imports).all {
                prop("modules") { functions -> functions.map { it.module() }.distinct() }.containsExactly(moduleName)
                prop("names") { functions -> functions.map { it.name() } }.containsAtLeast("proc_exit", "fd_write")
            }
        }
    }
}
