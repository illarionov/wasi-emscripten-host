/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.function

import arrow.core.left
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.FdFlag.FD_SYNC
import at.released.weh.filesystem.op.setfdflags.SetFdFlags
import at.released.weh.filesystem.test.fixtures.TestFileSystem
import at.released.weh.host.test.fixtures.TestEmbedderHost
import at.released.weh.wasi.preview1.type.Errno.INVAL
import at.released.weh.wasi.preview1.type.Errno.NOTSUP
import at.released.weh.wasi.preview1.type.FdflagsFlag.APPEND
import at.released.weh.wasi.preview1.type.FdflagsFlag.SYNC
import kotlin.experimental.or
import kotlin.test.Test
import kotlin.test.fail

class FdFdstatSetFlagsFunctionHandleTest {
    private val fs = TestFileSystem()
    private val setFlags = FdFdstatSetFlagsFunctionHandle(TestEmbedderHost(fileSystem = fs))

    @Test
    fun unknown_bits_should_reject_the_entire_request() {
        fs.onOperation(SetFdFlags) { fail("APPEND must not reach the file system") }
        assertThat(setFlags.execute(4, APPEND or Short.MIN_VALUE)).isEqualTo(INVAL)
    }

    @Test
    fun unsupported_changes_should_return_the_file_system_error() {
        fs.onOperation(SetFdFlags) { request ->
            // The backend must receive the complete set of requested flags.
            assertThat(request).isEqualTo(SetFdFlags(4, FD_APPEND or FD_SYNC))
            NotSupported("Cannot change sync mode").left()
        }
        assertThat(setFlags.execute(4, APPEND or SYNC)).isEqualTo(NOTSUP)
    }
}
