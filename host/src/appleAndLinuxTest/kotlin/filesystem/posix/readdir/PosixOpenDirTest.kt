/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.readdir

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import at.released.weh.filesystem.model.FileSystemErrno.NOTDIR
import at.released.weh.filesystem.posix.NativeDirectoryFd
import platform.posix.EBADF
import platform.posix.F_GETFD
import platform.posix.O_RDONLY
import platform.posix.close
import platform.posix.dup
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.open
import kotlin.test.Test

class PosixOpenDirTest {
    @Test
    fun failed_fdopendir_closes_only_the_duplicate() {
        // A valid descriptor for a non-directory makes fdopendir fail with ENOTDIR.
        val original = open("/dev/null", O_RDONLY)
        check(original >= 0) { "Cannot open /dev/null" }
        try {
            val duplicate = dup(original)
            check(duplicate >= 0) { "Cannot duplicate the descriptor" }
            val result = posixOpenDir(NativeDirectoryFd(duplicate))
            val status = fcntl(duplicate, F_GETFD)
            val error = errno
            if (status != -1) close(duplicate)

            // Preserve the original error and release the duplicate even without a directory stream.
            assertThat(result.leftOrNull()?.errno).isEqualTo(NOTDIR)
            assertThat(status).isEqualTo(-1)
            assertThat(error).isEqualTo(EBADF)

            // The caller still owns the original descriptor.
            assertThat(fcntl(original, F_GETFD)).isNotEqualTo(-1)
        } finally {
            close(original)
        }
    }
}
