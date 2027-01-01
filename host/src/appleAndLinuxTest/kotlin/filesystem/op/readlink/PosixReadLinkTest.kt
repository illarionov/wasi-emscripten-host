/*
 * Copyright 2027, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readlink

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FileSystemErrno.INVAL
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestFile
import platform.posix.truncate
import kotlin.test.Test

class PosixReadLinkTest : BaseFileSystemIntegrationTest() {
    @Test
    fun readlink_on_a_large_regular_file_should_return_inval() {
        // Create a sparse file whose size cannot fit in a ByteArray.
        val file = tempFolder.createTestFile("file", "")
        assertThat(truncate(file.toString(), Int.MAX_VALUE.toLong() + 1)).isEqualTo(0)

        createTestFileSystem().use { fs ->
            val result = fs.execute(ReadLink, ReadLink("file".toVirtualPath()))
            assertThat(result.leftOrNull()?.errno).isEqualTo(INVAL)
        }
    }
}
