/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.error.Nfile
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import kotlinx.atomicfu.locks.ReentrantLock
import kotlinx.atomicfu.locks.withLock

internal class FileDescriptorTable<V : Any>(
    initial: Map<FileDescriptor, V> = emptyMap(),
) : Iterable<V> {
    private val fds: MutableMap<FileDescriptor, V> = LinkedHashMap(initial)
    private val reserved = hashSetOf<FileDescriptor>()

    operator fun set(
        descriptor: FileDescriptor,
        handle: V,
    ) {
        require(descriptor !in fds && descriptor !in reserved) {
            "$descriptor already set"
        }
        fds[descriptor] = handle
    }

    /**
     * Reserves a guest descriptor before [openResource] can create or truncate a file.
     * A pending open runs outside [lock] and remains invisible to lookup, close and renumber.
     * On failure the number becomes available again, even if [openResource] throws.
     */
    inline fun open(
        lock: ReentrantLock,
        openResource: () -> Either<OpenError, V>,
    ): Either<OpenError, FileDescriptor> {
        val fd = lock.withLock {
            getFreeFd().onRight { reserved.add(it) }
        }.getOrElse { return it.left() }
        var resource: V? = null
        try {
            resource = openResource().getOrElse { return it.left() }
        } finally {
            lock.withLock {
                reserved.remove(fd)
                if (resource != null) {
                    fds[fd] = resource
                }
            }
        }
        return fd.right()
    }

    fun <E : FileSystemOperationError, R : V> allocate(
        resourceFactory: (FileDescriptor) -> Either<E, R>,
    ): Either<E, Pair<FileDescriptor, R>> = getFreeFd()
        .mapLeft {
            @Suppress("UNCHECKED_CAST")
            it as E
        }.flatMap { fd ->
            resourceFactory(fd)
                .onRight { channel: R ->
                    val old = fds.put(fd, channel)
                    require(old == null) { "File descriptor $fd already been allocated" }
                }
                .map { channel -> fd to channel }
        }

    operator fun get(@IntFileDescriptor fd: FileDescriptor): V? = fds[fd]

    fun release(@IntFileDescriptor fd: FileDescriptor): Either<BadFileDescriptor, V> {
        return fds.remove(fd)?.right() ?: BadFileDescriptor("Trying to remove already disposed file descriptor").left()
    }

    /**
     * Moves the resource at [fromFd] to [toFd] and returns the resource previously held at [toFd].
     * Both descriptors must be open. Renumbering a descriptor to itself succeeds and returns null.
     *
     * The caller holds the table lock during the move and closes the displaced resource after releasing it.
     */
    fun renumber(
        @IntFileDescriptor fromFd: FileDescriptor,
        @IntFileDescriptor toFd: FileDescriptor,
    ): Either<BadFileDescriptor, V?> {
        val source = fds[fromFd] ?: return BadFileDescriptor("Incorrect fromFd").left()
        return if (fromFd == toFd) {
            null.right()
        } else {
            val displaced = fds.remove(toFd) ?: return BadFileDescriptor("Incorrect toFd").left()
            fds.remove(fromFd)
            fds[toFd] = source
            displaced.right()
        }
    }

    override fun iterator(): Iterator<V> = fds.values.iterator()

    fun drain(): List<V> {
        val values = fds.values.toList()
        fds.clear()
        return values
    }

    private fun getFreeFd(): Either<Nfile, FileDescriptor> {
        for (no in MIN_FD..MAX_FD) {
            if (no !in fds && no !in reserved) {
                return no.right()
            }
        }
        return Nfile("file descriptor limit exhausted").left()
    }

    companion object {
        const val WASI_STDIN_FD: Int = 0
        const val WASI_STDOUT_FD: Int = 1
        const val WASI_STDERR_FD: Int = 2
        const val WASI_FIRST_PREOPEN_FD: Int = 3
        const val MIN_FD: Int = 5
        const val MAX_FD: Int = 1024
        const val INVALID_FD: FileDescriptor = -1
    }
}
