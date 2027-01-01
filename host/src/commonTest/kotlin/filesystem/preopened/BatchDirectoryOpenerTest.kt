/*
 * Copyright 2027, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.preopened

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.error.CloseError
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import kotlin.test.Test

class BatchDirectoryOpenerTest {
    private val opener = TestDirectoryOpener()
    private val data = PreopenedDirectory("data", "data".toVirtualPath())
    private val missing = PreopenedDirectory("missing", "missing".toVirtualPath())

    @Test
    fun failure_on_first_directory_should_close_the_working_directory() {
        val result = opener.preopen("cwd", listOf(missing))

        assertThat(result.leftOrNull()?.directory).isEqualTo(missing)
        assertThat(opener.closed).isEqualTo(listOf("cwd"))
    }

    @Test
    fun failure_after_opening_directories_should_close_each_once_and_preserve_the_open_error() {
        val result = opener.preopen("cwd", listOf(data, missing))

        assertThat(opener.closed).containsExactlyInAnyOrder("cwd", "data")
        assertThat(result.leftOrNull()?.error?.errno).isEqualTo(NOENT)
    }

    @Test
    fun failure_without_a_working_directory_should_close_only_opened_directories() {
        val result = opener.preopen(null, listOf(data, missing))

        assertThat(result.leftOrNull()?.directory).isEqualTo(missing)
        assertThat(opener.closed).isEqualTo(listOf("data"))
    }

    @Test
    fun success_should_leave_all_directories_open() {
        val result = opener.preopen("cwd", listOf(data)).getOrNull()

        assertThat(result?.currentWorkingDirectory?.getOrNull()).isEqualTo("cwd")
        assertThat(result?.preopenedDirectories).isEqualTo(listOf("data"))
        assertThat(opener.closed).isEmpty()
    }

    private class TestDirectoryOpener : BatchDirectoryOpener<PosixRealPath, String>(PosixRealPath) {
        val closed = mutableListOf<String>()

        override fun preopenDirectory(
            path: PosixRealPath,
            virtualPath: VirtualPath,
            baseDirectoryFd: String?,
        ): Either<OpenError, String> = if (path.kString == "missing") {
            NoEntry("Missing directory").left()
        } else {
            path.kString.right()
        }

        override fun closeResource(resource: String): Either<CloseError, Unit> {
            closed += resource
            return IoError("Simulated close failure").left()
        }
    }
}
