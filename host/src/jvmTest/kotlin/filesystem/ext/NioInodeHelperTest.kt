/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.ext

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import at.released.weh.filesystem.fdresource.nio.NioFileStat.ATTR_UNI_CTIME
import at.released.weh.filesystem.fdresource.nio.NioFileStat.ATTR_UNI_INO
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.path
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import kotlin.test.Test

class NioInodeHelperTest : BaseFileSystemIntegrationTest() {
    private val root by lazy { Paths.get(tempFolder.path().toString()) }

    @Test
    fun unix_inode_should_take_precedence_over_the_provider_key() {
        val inode = root.readOrGenerateInode(attributes(key = 42L), mapOf(ATTR_UNI_INO to 123L))
        assertThat(inode).isEqualTo(123L)
    }

    @Test
    fun numeric_keys_should_keep_all_64_bits_across_renames() {
        val key = 0x1_0000_0001L
        val attrs = attributes(key)
        assertThat(root.resolve("file").readOrGenerateInode(attrs, emptyMap())).isEqualTo(key)
        assertThat(root.resolve("moved").readOrGenerateInode(attrs, emptyMap())).isEqualTo(key)
    }

    @Test
    fun string_keys_with_the_same_java_hash_should_have_distinct_inodes() {
        val first = root.readOrGenerateInode(attributes(key = "Aa"), emptyMap())
        val second = root.readOrGenerateInode(attributes(key = "BB"), emptyMap())
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun names_with_the_same_java_hash_should_have_distinct_inodes_without_a_file_key() {
        // Both entries have the same creation time and collided with the old path hash.
        val attrs = attributes(key = null)
        val first = root.resolve("Aa").readOrGenerateInode(attrs, emptyMap())
        val second = root.resolve("BB").readOrGenerateInode(attrs, emptyMap())
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun metadata_changes_should_preserve_the_inode_without_a_file_key() {
        val attrs = attributes(key = null)
        val original = root.readOrGenerateInode(attrs, emptyMap())

        // Directory listings omit ctime, while stat can see a different ctime after each update.
        val updated = root.readOrGenerateInode(attrs, mapOf(ATTR_UNI_CTIME to FileTime.fromMillis(1)))
        assertThat(updated).isEqualTo(original)
    }

    private fun attributes(key: Any?): BasicFileAttributes {
        val attrs = Files.readAttributes(root, BasicFileAttributes::class.java)
        return object : BasicFileAttributes by attrs {
            override fun fileKey(): Any? = key
        }
    }
}
