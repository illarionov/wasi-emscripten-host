/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.readdir

/**
 * Describes the boundary of a guest directory mapping for `fd_readdir`.
 * Open directories inherit the mapping so a reopened root remains recognizable
 * after the original preopened descriptor has been closed.
 */
internal sealed interface DirectoryMapping<out ID : Any> {
    /** Allows the host parent to appear as `..`, including at the root of the mapping. */
    data object Unrestricted : DirectoryMapping<Nothing>

    /**
     * Identifies the preopened root by its full native identity [rootId].
     * Only directories distinct from that root may report their host parent.
     */
    data class Restricted<ID : Any>(val rootId: ID) : DirectoryMapping<ID>

    /** Keeps the mapping restricted when the host cannot identify its root. */
    data object UnknownRoot : DirectoryMapping<Nothing>

    companion object {
        /** Reads the root identity only for restricted mappings. A failed lookup yields [UnknownRoot]. */
        inline fun <ID : Any> forPreopen(
            isRootAccessAllowed: Boolean,
            readRootId: () -> ID?,
        ): DirectoryMapping<ID> = if (isRootAccessAllowed) {
            Unrestricted
        } else {
            readRootId()?.let { Restricted(it) } ?: UnknownRoot
        }
    }
}

/**
 * Determines how to report `..` without querying the host parent.
 * Compares full native identities before converting them to WASI inode numbers.
 * A preopen already supplies its own identity, so [readId] is only needed for other descriptors.
 */
internal inline fun <ID : Any> DirectoryMapping<ID>.resolveParent(
    isPreopened: Boolean,
    readId: () -> ID?,
    inode: (ID) -> Long,
): DirectoryParent = when (this) {
    DirectoryMapping.Unrestricted -> DirectoryParent.Native
    DirectoryMapping.UnknownRoot -> {
        val current = if (isPreopened) null else readId()
        if (current == null) DirectoryParent.Unknown else DirectoryParent.Self(inode(current))
    }

    is DirectoryMapping.Restricted -> {
        val current = if (isPreopened) rootId else readId()
        when (current) {
            null -> DirectoryParent.Unknown
            rootId -> DirectoryParent.Self(inode(rootId))
            else -> DirectoryParent.Native
        }
    }
}
