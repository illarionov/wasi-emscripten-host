/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.fdattributes

import arrow.core.getOrElse
import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.Filetype.DIRECTORY
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.op.fdrenumber.Fdrenumber
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.setfdflags.SetFdFlags
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.op.createForTestDirectory
import at.released.weh.filesystem.testutil.op.createForTestFile
import kotlin.test.Test
import kotlin.test.fail

class FdAttributesTest : BaseFileSystemIntegrationTest() {
    @Test
    fun changing_flags_preserves_the_file_type() {
        val file = tempFolder.createTestFile()
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open.createForTestFile(file)).getOrElse { fail(it.message) }

            // Read the initial attributes before enabling append mode.
            assertThat(fs.attributes(fd)).all {
                prop(FdAttributesResult::type).isEqualTo(REGULAR_FILE)
                prop(FdAttributesResult::flags).isEqualTo(0)
            }
            fs.execute(SetFdFlags, SetFdFlags(fd, FD_APPEND)).getOrElse { fail(it.message) }

            // The next query must reflect the new flags and the same file type.
            assertThat(fs.attributes(fd)).all {
                prop(FdAttributesResult::type).isEqualTo(REGULAR_FILE)
                prop(FdAttributesResult::flags).isEqualTo(FD_APPEND)
            }
        }
    }

    @Test
    fun renumber_replaces_the_destination_type() {
        val file = tempFolder.createTestFile()
        val dir = tempFolder.createTestDirectory()
        createTestFileSystem().use { fs ->
            val source = fs.execute(Open, Open.createForTestFile(file, O_RDONLY)).getOrElse { fail(it.message) }
            val target = fs.execute(Open, Open.createForTestDirectory(dir)).getOrElse { fail(it.message) }

            // Query both descriptors before moving the file onto the directory's descriptor number.
            assertThat(fs.attributes(source).type).isEqualTo(REGULAR_FILE)
            assertThat(fs.attributes(target).type).isEqualTo(DIRECTORY)
            fs.execute(Fdrenumber, Fdrenumber(source, target)).getOrElse { fail(it.message) }

            // The same number now identifies the file.
            assertThat(fs.attributes(target).type).isEqualTo(REGULAR_FILE)
        }
    }

    private fun FileSystem.attributes(fd: FileDescriptor): FdAttributesResult =
        execute(FdAttributes, FdAttributes(fd)).getOrElse { fail(it.message) }
}
