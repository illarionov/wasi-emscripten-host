/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.op.readdir

import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.posix.PosixDirectoryId
import kotlin.test.Test
import kotlin.test.fail

class DirectoryMappingTest {
    private val root = PosixDirectoryId(device = 1, inode = 7)

    @Test
    fun unrestricted_mappings_should_skip_identity_lookups() {
        val mapping = DirectoryMapping.forPreopen<PosixDirectoryId>(isRootAccessAllowed = true) {
            fail("Unexpected root lookup")
        }
        val parent = mapping.resolveParent(false, { fail("Unexpected directory lookup") }, PosixDirectoryId::inode)

        assertThat(parent).isEqualTo(DirectoryParent.Native)
    }

    @Test
    fun a_preopen_should_reuse_its_root_identity() {
        val mapping = DirectoryMapping.forPreopen(isRootAccessAllowed = false) { root }
        val parent = mapping.resolveParent(true, { fail("Unexpected second lookup") }, PosixDirectoryId::inode)

        assertThat(parent).isEqualTo(DirectoryParent.Self(root.inode))
    }

    @Test
    fun matching_inodes_on_different_devices_should_identify_distinct_directories() {
        val mapping = DirectoryMapping.Restricted(root)
        val other = root.copy(device = 2)
        val parent = mapping.resolveParent(false, { other }, PosixDirectoryId::inode)

        assertThat(parent).isEqualTo(DirectoryParent.Native)
    }

    @Test
    fun an_unidentified_preopen_should_report_unknown_inodes_without_retrying_the_lookup() {
        val mapping = DirectoryMapping.forPreopen<PosixDirectoryId>(isRootAccessAllowed = false) { null }
        val parent = mapping.resolveParent(true, { fail("Unexpected second lookup") }, PosixDirectoryId::inode)

        assertThat(parent).isEqualTo(DirectoryParent.Unknown)
        parent.checkSpecialEntries(0L)
    }

    @Test
    fun an_unknown_root_should_hide_the_host_parent() {
        val mapping = DirectoryMapping.forPreopen<PosixDirectoryId>(isRootAccessAllowed = false) { null }
        val parent = mapping.resolveParent(false, { root }, PosixDirectoryId::inode)

        // Without the root ID even a reopened directory may be the mapping root.
        assertThat(mapping).isEqualTo(DirectoryMapping.UnknownRoot)
        assertThat(parent).isEqualTo(DirectoryParent.Self(root.inode))
        parent.checkSpecialEntries(root.inode)
    }

    @Test
    fun an_unknown_current_directory_should_hide_both_inodes() {
        val mapping = DirectoryMapping.Restricted(root)
        val parent = mapping.resolveParent(false, { null }, PosixDirectoryId::inode)

        // Only the directory entries encode the unknown inode as zero.
        assertThat(parent).isEqualTo(DirectoryParent.Unknown)
        parent.checkSpecialEntries(0L)
    }

    private fun DirectoryParent.checkSpecialEntries(expectedInode: Long) {
        for ((index, name) in listOf(".", "..").withIndex()) {
            val cookie = index + 1L
            val entry = readEntry(name, cookie) { fail("Unexpected host lookup for $name") }
            assertThat(entry).all {
                prop(DirEntry::name).isEqualTo(name)
                prop(DirEntry::type).isEqualTo(Filetype.DIRECTORY)
                prop(DirEntry::inode).isEqualTo(expectedInode)
                prop(DirEntry::cookie).isEqualTo(cookie)
            }
        }
    }
}
