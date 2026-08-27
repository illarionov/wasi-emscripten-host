/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.fdresource.stdio

import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isZero
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import kotlinx.io.Buffer
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import kotlinx.io.readByteArray
import kotlin.test.Test

class ByteArrayStdioTest {
    @Test
    fun byteArraySinkReceivesTheRequestedSlices() {
        val sink = RecordingByteArraySink()

        val result = sink.transferFrom(
            listOf(
                FileSystemByteBuffer(byteArrayOf(0, 1, 2, 3), offset = 1, length = 2),
                FileSystemByteBuffer(byteArrayOf(4, 5, 6), offset = 0, length = 3),
            ),
        )

        assertThat(result).isEqualTo(5UL.right())
        assertThat(sink.received.toByteArray()).isEqualTo(byteArrayOf(1, 2, 4, 5, 6))
        assertThat(sink.rawWrites).isZero()
    }

    @Test
    fun byteArraySourcePreservesTheTailAfterAShortRead() {
        val source = RecordingByteArraySource(byteArrayOf(1, 2, 3, 4, 5))
        val first = ByteArray(4)
        val second = ByteArray(6)

        val result = source.transferTo(
            listOf(
                FileSystemByteBuffer(first, offset = 1, length = 2),
                FileSystemByteBuffer(second, offset = 2, length = 4),
            ),
        )

        assertThat(result).isEqualTo(5UL.right())
        assertThat(first).isEqualTo(byteArrayOf(0, 1, 2, 0))
        assertThat(second).isEqualTo(byteArrayOf(0, 0, 3, 4, 5, 0))
        assertThat(source.rawReads).isZero()
    }

    @Test
    fun rawStreamsWithoutArrayAccessUseTheBufferFallback() {
        val source = Buffer().apply { write(byteArrayOf(1, 2)) }
        val sink = Buffer()
        val guestMemory = byteArrayOf(0, 0, 0, 42)
        val destination = FileSystemByteBuffer(guestMemory, offset = 1, length = 3)
        val output = FileSystemByteBuffer(guestMemory, offset = 1, length = 2)

        val read = source.transferTo(listOf(destination))
        val written = sink.transferFrom(listOf(output))

        assertThat(listOf(read, written)).isEqualTo(listOf(2UL.right(), 2UL.right()))
        assertThat(guestMemory).isEqualTo(byteArrayOf(0, 1, 2, 42))
        assertThat(sink.readByteArray()).isEqualTo(byteArrayOf(1, 2))
    }

    private class RecordingByteArraySink : RawSink, ByteArrayStdioSink {
        val received = mutableListOf<Byte>()
        var rawWrites = 0

        override fun writeFromByteArray(source: ByteArray, startIndex: Int, endIndex: Int) {
            for (index in startIndex until endIndex) received += source[index]
        }

        override fun write(source: Buffer, byteCount: Long) {
            rawWrites += 1
        }

        override fun flush() = Unit
        override fun close() = Unit
    }

    private class RecordingByteArraySource(
        private val content: ByteArray,
    ) : RawSource, ByteArrayStdioSource {
        var rawReads = 0
        private var position = 0

        override fun readToByteArray(sink: ByteArray, startIndex: Int, endIndex: Int): Int {
            if (position == content.size) return -1
            val count = minOf(endIndex - startIndex, content.size - position)
            content.copyInto(sink, startIndex, position, position + count)
            position += count
            return count
        }

        override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
            rawReads += 1
            return -1
        }

        override fun close() = Unit
    }
}
