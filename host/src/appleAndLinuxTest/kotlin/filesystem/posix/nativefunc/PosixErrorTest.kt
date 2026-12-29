/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FileSystemErrno.AGAIN
import at.released.weh.filesystem.model.FileSystemErrno.LOOP
import at.released.weh.filesystem.model.FileSystemErrno.MLINK
import at.released.weh.filesystem.model.FileSystemErrno.ROFS
import at.released.weh.filesystem.model.FileSystemErrno.XDEV
import at.released.weh.filesystem.posix.NativeFileFd
import platform.posix.EAGAIN
import platform.posix.ELOOP
import platform.posix.EMLINK
import platform.posix.EROFS
import platform.posix.EXDEV
import kotlin.test.Test

class PosixErrorTest {
    @Test
    fun cross_device_operations_should_report_xdev() {
        // These errors come from renameat and linkat after path resolution.
        assertThat(EXDEV.errnoToRenameError().errno).isEqualTo(XDEV)
        assertThat(EXDEV.errnoToHardlinkError().errno).isEqualTo(XDEV)
    }

    @Test
    fun hard_link_limit_should_be_distinct_from_a_symlink_loop() {
        assertThat(EMLINK.errnoToHardlinkError().errno).isEqualTo(MLINK)
        assertThat(ELOOP.errnoToHardlinkError().errno).isEqualTo(LOOP)
    }

    @Test
    fun unlink_on_a_read_only_file_system_should_report_rofs() {
        assertThat(EROFS.errnoToUnlinkError().errno).isEqualTo(ROFS)
    }

    @Test
    fun nonblocking_read_without_data_should_report_again() {
        assertThat(EAGAIN.errnoToReadError(NativeFileFd(4), emptyList()).errno).isEqualTo(AGAIN)
    }
}
