/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.readdir

import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.op.readdir.withCookie

/**
 * Assigns ordinal cookies to a single host directory stream. The last entry can be requested
 * again when only part of its header or name fitted in the guest's buffer.
 */
internal class DirectoryCursor(
    source: DirEntrySequence,
) : AutoCloseable {
    private var source: DirEntrySequence? = source
    private var entries: Iterator<DirEntry>? = null
    private var last: DirEntry? = null
    private val position: Long get() = last?.cookie ?: 0L

    /** Cookie zero always starts a fresh listing. Only the last entry can be revisited. */
    fun canResume(cookie: Long): Boolean = cookie > 0 && cookie >= position - 1

    /** Reads the entry following [cookie], skipping any intervening entries only once. */
    fun read(cookie: Long): DirEntry? {
        return if (cookie == position - 1) {
            last
        } else {
            check(cookie >= position)
            readForward(cookie)
        }
    }

    private fun readForward(cookie: Long): DirEntry? {
        val iterator = entries ?: source?.iterator()?.also { entries = it } ?: return null
        var index = position
        var entry: DirEntry? = null
        while (index <= cookie && iterator.hasNext()) {
            entry = iterator.next()
            index++
        }
        // Only the final entry needs a cookie, even if a large prefix was skipped.
        if (entry != null) last = entry.withCookie(index)
        return if (index > cookie) {
            last
        } else {
            // Keep the final entry available for a retry without retaining the native stream or its buffer.
            close()
            null
        }
    }

    override fun close() {
        val stream = source
        source = null
        entries = null
        stream?.close()
    }
}
