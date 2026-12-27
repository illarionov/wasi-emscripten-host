/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.readlink

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FileSystemErrno.INVAL
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_FILE
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.restrictedFileSystem
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.ignore.annotations.IgnoreJvm
import at.released.weh.test.ignore.annotations.IgnoreMingw
import kotlin.test.Test
import kotlin.test.fail

class ReadLinkTest : BaseFileSystemIntegrationTest() {
    @Test
    public fun readlink_success_case() {
        restrictedFileSystem {
            createTestSymlink("../target", "root/testlink", SYMLINK_TO_FILE)
        }.use { fs ->
            val request = ReadLink("testlink".toVirtualPath(), tempFolderDirectoryFd)
            val symlinkTarget = fs.execute(ReadLink, request).getOrElse { fail(it.message) }

            assertThat(symlinkTarget.toString()).isEqualTo("../target")
        }
    }

    @Test
    @IgnoreJvm // NIO maps a missing link to IO.
    fun readlink_on_missing_path_returns_noent() {
        createTestFileSystem().use { fs ->
            val result = fs.execute(ReadLink, ReadLink("missing".toVirtualPath()))
            assertThat(result.leftOrNull()?.errno).isEqualTo(NOENT)
        }
    }

    @Test
    @IgnoreMingw // GetReparsePoint maps a regular file to IO.
    fun readlink_on_regular_file_returns_inval() {
        tempFolder.createTestFile("file", "content")
        createTestFileSystem().use { fs ->
            val result = fs.execute(ReadLink, ReadLink("file".toVirtualPath()))
            assertThat(result.leftOrNull()?.errno).isEqualTo(INVAL)
        }
    }
}
