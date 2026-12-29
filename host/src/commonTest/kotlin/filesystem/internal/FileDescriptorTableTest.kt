/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal

import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.MAX_FD
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.MIN_FD
import at.released.weh.filesystem.model.FileSystemErrno.BADF
import at.released.weh.filesystem.model.FileSystemErrno.NFILE
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.fail

class FileDescriptorTableTest {
    private val lock = reentrantLock()

    @Test
    fun a_pending_open_should_reserve_its_number_without_blocking_the_table() {
        val table = FileDescriptorTable<String>()
        val first = table.open(lock) {
            runBlocking(Dispatchers.Default) {
                // Another thread can use the table while the first open is waiting for the OS.
                check(lock.tryLock()) { "The open callback holds the descriptor table lock" }
                try {
                    assertThat(table[MIN_FD]).isNull()
                    assertThat(table.release(MIN_FD).leftOrNull()?.errno).isEqualTo(BADF)
                } finally {
                    lock.unlock()
                }
                assertThat(table.open(lock) { "second".right() }).isEqualTo((MIN_FD + 1).right())
            }
            "first".right()
        }

        // The first resource becomes visible only after its open completes.
        assertThat(first).isEqualTo(MIN_FD.right())
        assertThat(table[MIN_FD]).isEqualTo("first")
        assertThat(table[MIN_FD + 1]).isEqualTo("second")
    }

    @Test
    fun a_throwing_factory_should_release_the_last_reservation() {
        val table = FileDescriptorTable((MIN_FD until MAX_FD).associateWith { "occupied" })
        assertFailsWith<IllegalStateException> {
            table.open(lock) {
                // The pending reservation counts towards the limit, even before the resource exists.
                val result = table.open(lock) { fail("No slot available for this open") }
                assertThat(result.leftOrNull()?.errno).isEqualTo(NFILE)
                error("Open failed")
            }
        }

        assertThat(table.open(lock) { "last".right() }).isEqualTo(MAX_FD.right())
    }
}
