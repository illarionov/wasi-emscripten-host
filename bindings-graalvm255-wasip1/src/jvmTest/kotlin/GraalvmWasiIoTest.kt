/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.bytes
import assertk.assertions.isEqualTo
import assertk.assertions.isZero
import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDWR
import at.released.weh.filesystem.test.fixtures.stdio.TestSinkProvider
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.io.ByteSequence
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.nio.ByteOrder.LITTLE_ENDIAN
import kotlin.io.path.writeText
import kotlin.test.Test

class GraalvmWasiIoTest {
    @JvmField
    @Rule
    val folder = TemporaryFolder()

    @Test
    fun scatterReadAndGatherWriteUseTheCurrentFilePosition() {
        val file = folder.newFile().toPath()
        file.writeText("abcd....")
        EmbedderHost {
            fileSystem { addPreopenedDirectory(folder.root.absolutePath, "/data") }
        }.use { host ->
            val open = Open(file.fileName.toString().toVirtualPath(), DirectoryFd(3), O_RDWR, 0)
            val fd = host.fileSystem.execute(Open, open).getOrElse { error("Cannot open file: $it") }
            withGuest(host) { exports, memory ->
                memory.setVector(0, address = 100, length = 2)
                memory.setVector(1, address = 200, length = 2)

                val read = exports.invokeMember("read", fd, 2).asInt()

                assertThat(read).isZero()
                assertThat(memory.readBufferInt(LITTLE_ENDIAN, COUNT)).isEqualTo(4)

                // Reverse the buffers. The file position must be exactly four bytes past the start.
                memory.setVector(0, address = 200, length = 2)
                memory.setVector(1, address = 100, length = 2)

                val write = exports.invokeMember("write", fd, 2).asInt()

                assertThat(write).isZero()
                assertThat(file).bytes().isEqualTo("abcdcdab".encodeToByteArray())
            }
        }
    }

    @Test
    fun standardStreamsCopyAllSegmentsAndPreserveBytesAfterAShortRead() {
        val input = "0123456789".repeat(2000)
        val output = TestSinkProvider()
        EmbedderHost {
            stdin = TestSourceProvider(input)
            stdout = output
        }.use { host ->
            withGuest(host) { exports, memory ->
                val address = 100
                memory.setVector(0, address, length = input.length + 1)
                // The last byte belongs to the guest. The short read should leave it untouched.
                memory.writeBufferByte((address + input.length).toLong(), '!'.code.toByte())

                val read = exports.invokeMember("read", STDIN, 1).asInt()

                assertThat(read).isZero()
                assertThat(memory.readBufferInt(LITTLE_ENDIAN, COUNT)).isEqualTo(input.length)

                val write = exports.invokeMember("write", STDOUT, 1).asInt()

                assertThat(write).isZero()
                assertThat(output.readContent()).isEqualTo("$input!")
            }
        }
    }

    private fun withGuest(host: EmbedderHost, test: (Value, Value) -> Unit) {
        Context.create("wasm").use { context ->
            val source = Source.newBuilder("wasm", ByteSequence.create(GUEST), "io").build()
            val instance = GraalvmWasiPreview1Builder().setHost(host).instantiate(context, context.eval(source))
            val exports = instance.getMember("exports")
            test(exports, exports.getMember("memory"))
        }
    }

    private fun Value.setVector(index: Int, address: Int, length: Int) {
        val start = index * 2L * Int.SIZE_BYTES
        writeBufferInt(LITTLE_ENDIAN, start, address)
        writeBufferInt(LITTLE_ENDIAN, start + Int.SIZE_BYTES, length)
    }

    private companion object {
        const val STDIN = 0
        const val STDOUT = 1
        const val COUNT = 16L

        // Compiled with wat2wasm
        // (module
        //   (import "wasi_snapshot_preview1" "fd_read" (func $read (param i32 i32 i32 i32) (result i32)))
        //   (import "wasi_snapshot_preview1" "fd_write" (func $write (param i32 i32 i32 i32) (result i32)))
        //   (memory (export "memory") 1)
        //   (func (export "read") (param i32 i32) (result i32)
        //     (call $read (local.get 0) (i32.const 0) (local.get 1) (i32.const 16)))
        //   (func (export "write") (param i32 i32) (result i32)
        //     (call $write (local.get 0) (i32.const 0) (local.get 1) (i32.const 16))))
        val GUEST = (
            "0061736d01000000010f0260047f7f7f7f017f60027f7f017f02440216776173695f736e61707368" +
                    "6f745f70726576696577310766645f72656164000016776173695f736e617073686f745f70726576" +
                    "696577310866645f7772697465000003030201010503010001071903066d656d6f72790200047265" +
                    "6164000205777269746500030a1b020c00200041002001411010000b0c0020004100200141101001" +
                    "0b"
            ).hexToByteArray()
    }
}
