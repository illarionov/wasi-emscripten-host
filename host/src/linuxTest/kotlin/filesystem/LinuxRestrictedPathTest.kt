/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.linux.fdresource.LinuxFileSystemState
import at.released.weh.filesystem.linux.native.linuxMkdir
import at.released.weh.filesystem.model.FileModeFlag.S_IRWXU
import at.released.weh.filesystem.model.FileSystemErrno.NOTSUP
import at.released.weh.filesystem.op.chmod.Chmod
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.test.fixtures.stdio.TestStandardInputOutput
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isDirectory
import at.released.weh.test.filesystem.assertions.isNotExists
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.fail

class LinuxRestrictedPathTest : BaseFileSystemIntegrationTest() {
    @Test
    fun chmod_uses_the_resolved_file_when_supported() {
        tempFolder.createTestFile("file", "inside")
        tempFolder.createTestSymlink("file", "alias")
        createTestFileSystem().use { fs ->
            val file = Stat("file".toVirtualPath())
            val before = fs.execute(Stat, file).getOrElse { fail(it.message) }
            val result = fs.execute(Chmod, Chmod("alias".toVirtualPath(), mode = S_IRWXU))
            val after = fs.execute(Stat, file).getOrElse { fail(it.message) }

            // Older kernels must leave the file untouched when AT_EMPTY_PATH is unavailable.
            result.fold(
                ifLeft = {
                    assertThat(it.errno).isEqualTo(NOTSUP)
                    assertThat(after.mode).isEqualTo(before.mode)
                },
                ifRight = { assertThat(after.mode).isEqualTo(S_IRWXU) },
            )
        }
    }

    @Test
    fun replacing_a_parent_after_lookup_does_not_redirect_the_operation() {
        val parent = tempFolder.createTestDirectory("root/sub")
        restrictedState().use { state ->
            state.pathResolver.withDirectoryEntry(
                "sub/new".toVirtualPath(),
                tempFolderDirectoryFd,
                ResolvePathError::toResolveRelativePathErrors,
            ) { base, path ->
                // Replace the parent between resolution and the final syscall.
                SystemFileSystem.atomicMove(parent, tempFolder.path("root/moved"))
                tempFolder.createTestSymlink("..", "root/sub")
                linuxMkdir(base, path, S_IRWXU, true)
            }.getOrElse { fail(it.message) }

            // The held descriptor still points to the original directory.
            assertThat(tempFolder.path("root/moved/new")).isDirectory()
            assertThat(tempFolder.path("new")).isNotExists()
        }
    }

    private fun restrictedState() = LinuxFileSystemState.create(
        stdio = TestStandardInputOutput(),
        currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(tempFolder.path("root").toString()),
        preopenedDirectories = emptyList(),
        isRootAccessAllowed = false,
    )
}
