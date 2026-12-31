/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.model.BaseDirectory.CurrentWorkingDirectory
import at.released.weh.filesystem.model.FileSystemErrno.NAMETOOLONG
import at.released.weh.filesystem.op.symlink.Symlink
import at.released.weh.filesystem.test.fixtures.stdio.TestStandardInputOutput
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.windows.fdresource.WindowsFileSystemState
import at.released.weh.filesystem.windows.win32api.windowsCreateHardLink
import at.released.weh.test.filesystem.assertions.createJunction
import at.released.weh.test.filesystem.assertions.isNotExists
import kotlinx.io.files.Path
import platform.windows.MAXIMUM_REPARSE_DATA_BUFFER_SIZE
import platform.windows.MoveFileW
import kotlin.test.Test
import kotlin.test.fail

class WindowsDirectoryEntryTest : BaseFileSystemIntegrationTest() {
    @Test
    fun replacing_the_parent_with_a_junction_should_not_redirect_a_pending_link() {
        val root = tempFolder.createTestDirectory("root")
        val parent = tempFolder.createTestDirectory("root\\parent")
        val outside = tempFolder.createTestDirectory("outside")
        tempFolder.createTestFile("root/file", "inside")

        WindowsFileSystemState.create(
            stdio = TestStandardInputOutput(),
            isRootAccessAllowed = false,
            cwd = CurrentWorkingDirectoryConfig.Path(root.toString()),
            preopenedDirectories = emptyList(),
        ).use { state ->
            val resolver = state.pathResolver
            resolver.withDirectoryEntry(CurrentWorkingDirectory, "parent/new".toVirtualPath()) { entry, _ ->
                // Replace the parent after lookup and before creating the link, without racing two threads.
                check(MoveFileW(parent.toString(), Path(root, "moved").toString()) != 0)
                createJunction(target = outside, junction = parent).use {
                    resolver.executeWithOpenFileHandle<FileSystemOperationError, Unit>(
                        baseDirectory = CurrentWorkingDirectory,
                        path = "file".toVirtualPath(),
                        errorMapper = { it },
                    ) { source ->
                        windowsCreateHardLink(source, entry)
                    }.getOrElse { fail(it.message) }
                }
            }.getOrElse { fail(it.message) }
        }

        // The link belongs to the original directory, even though it now has a different name.
        assertThat(tempFolder.readFileContentToString("root/moved/new")).isEqualTo("inside")
        assertThat(tempFolder.path("outside/new")).isNotExists()
    }

    @Test
    fun an_oversized_symlink_target_should_not_leave_an_empty_file() {
        val target = "a".repeat(MAXIMUM_REPARSE_DATA_BUFFER_SIZE).toVirtualPath()
        createTestFileSystem().use { fs ->
            val request = Symlink(target, "link".toVirtualPath())
            assertThat(fs.execute(Symlink, request).leftOrNull()?.errno).isEqualTo(NAMETOOLONG)
        }

        // Failure to set the reparse data must undo the initial FILE_CREATE.
        assertThat(tempFolder.path("link")).isNotExists()
    }
}
