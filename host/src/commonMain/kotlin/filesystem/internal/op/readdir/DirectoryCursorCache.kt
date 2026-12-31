/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.readdir

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.CloseError
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.ReadDirError
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Start
import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock
import kotlinx.io.IOException

// Limit retained host handles even when the guest abandons many listings after the first page.
private const val MAX_IDLE_CURSORS = 16

/**
 * Bounds the number of idle directory streams per file system. Each open directory owns a [Slot]
 * that follows its resource across fd_renumber. Active pages always own their cursors exclusively.
 */
internal class DirectoryCursorCache(
    private val capacity: Int = MAX_IDLE_CURSORS,
) {
    private val lock = reentrantLock()
    private val idle = linkedMapOf<Slot, DirectoryCursor>()

    /** Tracks the most recent listing of one directory, including after a rewind or invalidation. */
    inner class Slot {
        private var generation = 0L

        fun open(
            start: DirSequenceStartPosition,
            openStream: () -> Either<ReadDirError, DirEntrySequence>,
        ): Either<ReadDirError, DirEntrySequence> {
            val cookie = when (start) {
                Start -> 0L
                is Cookie -> start.cookie.coerceAtLeast(0)
            }
            val (previous, pageId) = lock.withLock {
                generation++
                idle.remove(this) to generation
            }
            val cursor = if (previous != null && previous.canResume(cookie)) {
                previous
            } else {
                previous?.closeStream()?.let { return it.left() }
                DirectoryCursor(openStream().getOrElse { return it.left() })
            }
            return DirectoryPage(this, pageId, cursor, cookie).right()
        }

        /** Drops the idle stream. Pages in use may finish, but cannot return their cursors. */
        fun invalidate(): Either<CloseError, Unit> {
            val cursor = lock.withLock {
                generation++
                idle.remove(this)
            }
            return cursor?.closeStream()?.left() ?: Unit.right()
        }

        /** A late close must not undo a rewind or restore a cursor after its descriptor was closed. */
        fun recycle(pageId: Long, cursor: DirectoryCursor) {
            val discarded = lock.withLock {
                if (pageId == generation) {
                    idle[this] = cursor
                    if (idle.size > capacity) idle.remove(idle.keys.first()) else null
                } else {
                    cursor
                }
            }
            // Eviction can release an unrelated directory. Its close error does not belong to this page.
            discarded?.closeStream()
        }
    }
}

private fun DirectoryCursor.closeStream(): IoError? = try {
    close()
    null
} catch (error: IOException) {
    IoError("Failed to close directory stream: ${error.message}")
}

/** A single-use view of a cursor. A failed read always discards the underlying stream. */
private class DirectoryPage(
    private val slot: DirectoryCursorCache.Slot,
    private val id: Long,
    private val cursor: DirectoryCursor,
    private var cookie: Long,
) : DirEntrySequence {
    private val started = atomic(false)
    private val closed = atomic(false)
    private var reusable = false

    override fun iterator(): Iterator<DirEntry> {
        check(!closed.value) { "Stream is closed" }
        check(!started.getAndSet(true)) { "Iterator should be used only once" }
        return object : AbstractIterator<DirEntry>() {
            override fun computeNext() {
                check(!closed.value) { "Stream is closed" }
                // A failed read can leave the host iterator at an unknown position.
                reusable = false
                val entry = cursor.read(cookie)
                reusable = true
                if (entry != null) {
                    cookie = entry.cookie
                    setNext(entry)
                } else {
                    done()
                }
            }
        }
    }

    override fun close() {
        if (closed.getAndSet(true)) return
        if (reusable) {
            slot.recycle(id, cursor)
        } else {
            cursor.close()
        }
    }

    override fun toString(): String = "DirectoryPage(cookie=$cookie, closed=${closed.value})"
}
