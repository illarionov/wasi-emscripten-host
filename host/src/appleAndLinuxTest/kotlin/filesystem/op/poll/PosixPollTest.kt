/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.poll

import arrow.core.getOrElse
import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.prop
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_STDIN_FD
import at.released.weh.filesystem.model.FileSystemErrno.SUCCESS
import at.released.weh.filesystem.op.poll.Event.FileDescriptorEvent
import at.released.weh.filesystem.op.poll.FileDescriptorEventType.READ
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.stdio.PosixFdSource
import at.released.weh.filesystem.stdio.StdioSource
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import platform.posix.O_RDONLY
import platform.posix.close
import platform.posix.open
import kotlin.test.Test
import kotlin.test.fail

class PosixPollTest {
    @Test
    fun poll_returns_native_readiness_without_a_timer() {
        // Reading /dev/null reaches EOF immediately, so native poll can report readiness without input.
        val fd = open("/dev/null", O_RDONLY)
        check(fd >= 0) { "Cannot open /dev/null" }
        try {
            DefaultTestFileSystem<FileSystemEngineConfig> {
                currentWorkingDirectory = CurrentWorkingDirectoryConfig.Inactive
                // Give guest stdin a native descriptor so the backend uses POSIX poll.
                stdio {
                    stdinProvider = StdioSource.Provider { PosixFdSource.create(NativeFileFd(fd)) }
                }
            }.use { fs ->
                val read = FileDescriptorSubscription(
                    userdata = 17,
                    fileDescriptor = WASI_STDIN_FD,
                    type = READ,
                )

                // A single read subscription exercises the wait path without a clock deadline.
                val events = fs.execute(
                    Poll,
                    Poll(listOf(read)),
                ).getOrElse { fail("Poll failed: $it") }

                assertThat(events.single())
                    .isInstanceOf<FileDescriptorEvent>()
                    .all {
                        prop(FileDescriptorEvent::userdata).isEqualTo(read.userdata)
                        prop(FileDescriptorEvent::errno).isEqualTo(SUCCESS)
                        prop(FileDescriptorEvent::type).isEqualTo(READ)
                    }
            }
        } finally {
            close(fd)
        }
    }
}
