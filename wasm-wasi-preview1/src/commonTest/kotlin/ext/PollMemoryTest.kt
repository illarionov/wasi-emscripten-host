/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.prop
import at.released.weh.filesystem.op.poll.Event.FileDescriptorEvent
import at.released.weh.filesystem.op.poll.FileDescriptorEventType
import at.released.weh.filesystem.op.poll.Subscription.FileDescriptorSubscription
import at.released.weh.wasi.preview1.ext.EventMapper.writeTo
import at.released.weh.wasi.preview1.type.Eventtype
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlin.test.Test

class PollMemoryTest {
    @Test
    fun subscriptionsAreFortyEightBytesApart() {
        val memory = TestMemory(96).apply {
            writeI8(8, Eventtype.FD_READ.code.toByte())
            writeI32(16, 3)

            writeI64(48, 42L)
            writeI8(56, Eventtype.FD_WRITE.code.toByte())
            writeI32(64, 5)
        }

        val subscriptions = SubscriptionMapper.readFileSystemSubscriptions(memory, address = 0, count = 2)

        assertThat(subscriptions.last()).isInstanceOf(FileDescriptorSubscription::class).all {
            prop(FileDescriptorSubscription::userdata).isEqualTo(42L)
            prop(FileDescriptorSubscription::fileDescriptor).isEqualTo(5)
            prop(FileDescriptorSubscription::type).isEqualTo(FileDescriptorEventType.WRITE)
        }
    }

    @Test
    fun eventClearsPaddingAndLeavesAdjacentBytesUntouched() {
        val memory = TestMemory(34)
        val event = FileDescriptorEvent(
            userdata = 42,
            fileDescriptor = 3,
            type = FileDescriptorEventType.READ,
            bytesAvailable = 256,
            isHangup = true,
        )
        val expected = ByteArray(34).apply {
            this[0] = TestMemory.MEMORY_FILL_BYTE
            this[1] = 42
            this[11] = Eventtype.FD_READ.code.toByte()
            this[18] = 1 // 256 in little-endian order starts with 0x00, 0x01.
            this[25] = 1 // FD_READWRITE_HANGUP
            this[33] = TestMemory.MEMORY_FILL_BYTE
        }

        event.writeTo(memory, address = 1)

        assertThat(memory.bytes).isEqualTo(expected)
    }
}
