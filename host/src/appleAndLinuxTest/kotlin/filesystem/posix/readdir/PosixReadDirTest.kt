/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.readdir

import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import assertk.tableOf
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.model.Filetype.UNKNOWN
import at.released.weh.filesystem.op.readdir.DirEntry
import kotlinx.cinterop.cValue
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import platform.posix.DT_REG
import platform.posix.DT_UNKNOWN
import platform.posix.dirent
import kotlin.test.Test

private const val KNOWN_INODE = 42L

class PosixReadDirTest {
    @Test
    fun directory_entries_should_preserve_type_and_inode_independently() {
        tableOf("nativeType", "inode", "expectedType")
            .row(DT_UNKNOWN, KNOWN_INODE, UNKNOWN)
            .row(DT_REG, 0L, REGULAR_FILE)
            .forAll { nativeType, inode, expectedType ->
                val entry = cValue<dirent> {
                    d_type = nativeType.toUByte()
                    d_ino = inode.convert()
                }.useContents { toDirEntry("file") }

                // A missing field must not erase the other value supplied by readdir.
                assertThat(entry).all {
                    prop(DirEntry::type).isEqualTo(expectedType)
                    prop(DirEntry::inode).isEqualTo(inode)
                }
            }
    }
}
