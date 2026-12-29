/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.setfdflags

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.FdFlag.FD_DSYNC
import at.released.weh.filesystem.model.FdFlag.FD_NONBLOCK
import at.released.weh.filesystem.model.FdFlag.FD_RSYNC
import at.released.weh.filesystem.model.FdFlag.FD_SYNC
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.FileSystemErrno.NOTSUP
import at.released.weh.filesystem.op.fdattributes.FdAttributes
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestFile
import at.released.weh.test.ignore.annotations.IgnoreApple
import at.released.weh.test.ignore.annotations.IgnoreJvm
import at.released.weh.test.ignore.annotations.IgnoreMingw
import at.released.weh.test.ignore.annotations.IgnoreNative
import kotlin.test.Test
import kotlin.test.fail

class SetFdflagsTest : BaseFileSystemIntegrationTest() {
    @Test
    fun changing_append_should_preserve_the_sync_mode() = withOpenFile(FD_SYNC) { fd ->
        // Some platforms report multiple flags for the same native sync mode.
        val initial = flags(fd)
        setFlags(fd, FD_SYNC or FD_APPEND)
        assertThat(flags(fd)).isEqualTo(initial or FD_APPEND)

        // Passing the original flags back should only clear append.
        setFlags(fd, initial)
        assertThat(flags(fd)).isEqualTo(initial)
    }

    @Test
    @IgnoreApple // The Apple backend passes sync requests to F_SETFL without checking for a mode change.
    @IgnoreMingw // The Windows backend applies APPEND even when it ignores the requested sync mode.
    fun enabling_sync_should_fail_before_changing_append() = withOpenFile(0) { fd ->
        for (sync in listOf(FD_DSYNC, FD_RSYNC, FD_SYNC)) {
            assertRejected(fd, sync)
            assertRejected(fd, FD_APPEND or sync)
            assertRejected(fd, FD_NONBLOCK or sync)
        }
    }

    @Test
    @IgnoreApple // The Apple backend allows F_SETFL to clear the sync mode.
    @IgnoreMingw // The Windows backend clears APPEND and silently retains the sync mode.
    fun disabling_sync_should_preserve_all_flags() = withOpenFile(FD_APPEND or FD_SYNC) { fd ->
        assertRejected(fd, 0)
    }

    @Test
    @IgnoreApple // The POSIX flag mapper drops unknown bits before F_SETFL on Apple platforms.
    @IgnoreMingw // The Windows backend checks only APPEND and ignores unknown bits.
    fun unknown_flags_should_fail_before_changing_append() = withOpenFile(0) { fd ->
        assertRejected(fd, FD_APPEND or Int.MIN_VALUE)
    }

    @Test
    @IgnoreNative // This checks the NIO FileChannel restriction on changing NONBLOCK after open.
    fun nio_should_reject_nonblock_before_changing_append() = withOpenFile(0) { fd ->
        assertRejected(fd, FD_NONBLOCK)
        assertRejected(fd, FD_APPEND or FD_NONBLOCK)
    }

    @Test
    @IgnoreJvm // NIO rejects changes to NONBLOCK.
    @IgnoreMingw // The Windows backend ignores NONBLOCK.
    fun posix_should_allow_changing_nonblock_and_append_together() = withOpenFile(0) { fd ->
        setFlags(fd, FD_NONBLOCK or FD_APPEND)
        assertThat(flags(fd)).isEqualTo(FD_NONBLOCK or FD_APPEND)

        setFlags(fd, 0)
        assertThat(flags(fd)).isEqualTo(0)
    }

    private fun withOpenFile(initialFlags: Fdflags, block: FileSystem.(FileDescriptor) -> Unit) {
        val file = tempFolder.createTestFile()
        createTestFileSystem().use { fs ->
            val request = Open.createForTestFile(file, fdflags = initialFlags)
            val fd = fs.execute(Open, request).getOrElse { fail(it.message) }
            fs.block(fd)
        }
    }

    private fun FileSystem.assertRejected(fd: FileDescriptor, requested: Fdflags) {
        val initial = flags(fd)
        val result = execute(SetFdFlags, SetFdFlags(fd, requested))

        // The entire change must fail, including any supported flags in the request.
        assertThat(result.leftOrNull()?.errno).isEqualTo(NOTSUP)
        assertThat(flags(fd)).isEqualTo(initial)
    }

    private fun FileSystem.setFlags(fd: FileDescriptor, flags: Fdflags) {
        execute(SetFdFlags, SetFdFlags(fd, flags)).getOrElse { fail(it.message) }
    }

    private fun FileSystem.flags(fd: FileDescriptor): Fdflags =
        execute(FdAttributes, FdAttributes(fd)).getOrElse { fail(it.message) }.flags
}
