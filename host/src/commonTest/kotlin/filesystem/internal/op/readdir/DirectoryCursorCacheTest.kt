/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.readdir

import arrow.core.getOrElse
import arrow.core.right
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.fail

class DirectoryCursorCacheTest {
    private val cache = DirectoryCursorCache(capacity = 1)
    private val slot = cache.Slot()
    private var opens = 0
    private var advances = 0
    private var closes = 0

    @Test
    fun single_entry_pages_should_traverse_the_directory_once() {
        var cookie = 0L
        repeat(64) { index ->
            val entry = page(cookie).use { it.first() }
            assertThat(entry.name).isEqualTo(index.toString())
            cookie = entry.cookie
        }

        // The final call observes EOF and releases the stream.
        assertThat(page(cookie).use { it.toList() }).isEmpty()
        assertThat(advances).isEqualTo(64)
        assertThat(opens).isEqualTo(1)
        assertThat(closes).isEqualTo(1)
    }

    @Test
    fun retrying_a_partial_entry_should_not_advance_the_stream_again() {
        val first = read(0, 4)
        val lastComplete = first[2].cookie

        // Even repeated retries with a short buffer must return the same fourth entry.
        repeat(3) {
            assertThat(read(lastComplete, 1).single()).isEqualTo(first.last())
        }
        assertThat(advances).isEqualTo(4)
        assertThat(read(first.last().cookie, 1).single().name).isEqualTo("4")
        assertThat(advances).isEqualTo(5)
        slot.invalidate()
    }

    @Test
    fun seeking_forward_should_only_skip_unread_entries() {
        read(0, 2)
        assertThat(read(6, 1).single().cookie).isEqualTo(7L)
        assertThat(advances).isEqualTo(7)

        // A cookie past EOF stops at the end, even on a second request.
        repeat(2) { assertThat(read(Long.MAX_VALUE, 1)).isEmpty() }
        assertThat(advances).isEqualTo(64)
        assertThat(closes).isEqualTo(1)
        assertThat(read(63, 1).single().name).isEqualTo("63")
        assertThat(opens).isEqualTo(1)
    }

    @Test
    fun an_old_cookie_or_rewind_should_open_a_fresh_listing() {
        read(0, 5)
        assertThat(read(1, 1).single().name).isEqualTo("1")
        assertThat(read(0, 1).single().name).isEqualTo("0")
        assertThat(opens).isEqualTo(3)
        assertThat(closes).isEqualTo(2)
        slot.invalidate()
        assertThat(closes).isEqualTo(3)
    }

    @Test
    fun overlapping_pages_should_use_independent_cursors() {
        page(0).use { first ->
            val iterator = first.iterator()
            assertThat(iterator.next().name).isEqualTo("0")
            assertThat(read(0, 4).last().name).isEqualTo("3")
            assertThat(iterator.next().name).isEqualTo("1")
        }

        // Closing the older page must leave the newer page's continuation intact.
        assertThat(read(4, 1).single().name).isEqualTo("4")
        assertThat(advances).isEqualTo(7)
        assertThat(closes).isEqualTo(1)
        slot.invalidate()
    }

    @Test
    fun invalidation_should_prevent_an_active_page_from_restoring_its_cursor() {
        val active = page(0)
        active.first()
        slot.invalidate()
        active.close()
        active.close()
        assertThat(closes).isEqualTo(1)
        assertThat(read(1, 1).single().name).isEqualTo("1")
        assertThat(opens).isEqualTo(2)
        slot.invalidate()
    }

    @Test
    fun a_read_error_while_skipping_should_discard_the_cursor() {
        assertFailure { page(3, failAt = 1).use { it.first() } }.isInstanceOf<IOException>()
        assertThat(closes).isEqualTo(1)
        assertThat(read(1, 1).single().name).isEqualTo("1")
        assertThat(opens).isEqualTo(2)
        slot.invalidate()
    }

    @Test
    fun evicting_a_cursor_should_close_its_stream_and_allow_replay() {
        val other = cache.Slot()
        read(0, 4)
        page(0, owner = other).use { it.first() }
        assertThat(closes).isEqualTo(1)

        // Resuming a displaced cursor reopens the stream and skips the previously returned prefix.
        assertThat(read(4, 1).single().name).isEqualTo("4")
        assertThat(opens).isEqualTo(3)
        assertThat(closes).isEqualTo(2)
        slot.invalidate()
    }

    @Test
    fun reading_an_empty_directory_should_close_the_stream() {
        assertThat(page(0, count = 0).use { it.toList() }).isEmpty()
        assertThat(closes).isEqualTo(1)
    }

    @Test
    fun an_initial_cookie_should_skip_the_prefix_and_number_remaining_entries() {
        val entries = page(1, count = 3).use { it.toList() }
        assertThat(entries.map { it.name to it.cookie }).isEqualTo(listOf("1" to 2L, "2" to 3L))
        assertThat(read(3, 1)).isEmpty()
        assertThat(read(4, 1)).isEmpty()
    }

    private fun read(cookie: Long, size: Int): List<DirEntry> = page(cookie).use { it.take(size).toList() }

    private fun page(
        cookie: Long,
        failAt: Int? = null,
        count: Int = 64,
        owner: DirectoryCursorCache.Slot = slot,
    ): DirEntrySequence = owner.open(Cookie(cookie)) {
        opens++
        CountingStream(failAt, count).right()
    }.getOrElse { fail(it.message) }

    private inner class CountingStream(private val failAt: Int?, private val count: Int) : DirEntrySequence {
        override fun iterator(): Iterator<DirEntry> = (0 until count).asSequence().map { index ->
            if (index == failAt) throw IOException("Read failed")
            advances++
            DirEntry(index.toString(), REGULAR_FILE, index.toLong(), 0)
        }.iterator()

        override fun close() {
            closes++
        }

        override fun toString(): String = "CountingStream"
    }
}
