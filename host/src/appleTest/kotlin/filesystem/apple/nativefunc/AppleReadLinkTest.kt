/*
 * Copyright 2027, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.apple.nativefunc

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd.Companion.CURRENT_WORKING_DIRECTORY
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestSymlink
import kotlin.test.Test
import kotlin.test.fail

class AppleReadLinkTest : BaseFileSystemIntegrationTest() {
    @Test
    fun readlink_should_return_the_full_target_even_with_a_stale_size_hint() {
        val expected = "target"
        val targetSize = expected.encodeToByteArray().size.toLong()
        val link = tempFolder.createTestSymlink(expected, "link")
        val path = PosixRealPath.create(link.toString()).getOrElse { fail(it.toString()) }

        // Exercise an exact fit, a truncated read and an out-of-range size hint.
        for (size in listOf(targetSize - 1, 1L, Long.MAX_VALUE)) {
            val target = appleReadLink(CURRENT_WORKING_DIRECTORY, path, size).getOrElse { fail(it.message) }
            assertThat(target.kString).isEqualTo(expected)
        }
    }
}
