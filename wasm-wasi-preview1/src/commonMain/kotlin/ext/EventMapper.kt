/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

@file:Suppress("MagicNumber")

package at.released.weh.wasi.preview1.ext

import at.released.weh.filesystem.op.poll.FileDescriptorEventType
import at.released.weh.wasi.preview1.type.EventrwflagsFlag.FD_READWRITE_HANGUP
import at.released.weh.wasi.preview1.type.Eventtype
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory
import at.released.weh.filesystem.op.poll.Event as FileSystemEvent

internal object EventMapper {
    internal const val EVENT_PACKED_SIZE = 32

    internal fun FileSystemEvent.writeTo(memory: Memory, address: WasmPtr) {
        val eventType: Eventtype
        val bytesAvailable: Long
        val flags: Short
        when (this) {
            is FileSystemEvent.ClockEvent -> {
                eventType = Eventtype.CLOCK
                bytesAvailable = 0
                flags = 0
            }

            is FileSystemEvent.FileDescriptorEvent -> {
                eventType = when (type) {
                    FileDescriptorEventType.READ -> Eventtype.FD_READ
                    FileDescriptorEventType.WRITE -> Eventtype.FD_WRITE
                }
                bytesAvailable = this.bytesAvailable
                flags = if (isHangup) FD_READWRITE_HANGUP else 0
            }
        }

        with(memory) {
            writeI64(address, userdata)
            writeI16(address + 8, errno.toWasiErrno().code.toShort())
            writeI8(address + 10, eventType.code.toByte())
            writeI8(address + 11, 0)
            writeI32(address + 12, 0)
            writeI64(address + 16, bytesAvailable)
            writeI16(address + 24, flags)
            writeI16(address + 26, 0)
            writeI32(address + 28, 0)
        }
    }
}
