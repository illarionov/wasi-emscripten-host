/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.wasi.preview1.type.Errno
import kotlin.test.Test

class FileSystemErrnoExtTest {
    @Test
    fun cross_device_operations_and_sandbox_violations_should_have_distinct_errors() {
        assertThat(FileSystemErrno.XDEV.toWasiErrno()).isEqualTo(Errno.XDEV)
        assertThat(FileSystemErrno.NOTCAPABLE.toWasiErrno()).isEqualTo(Errno.NOTCAPABLE)
    }
}
