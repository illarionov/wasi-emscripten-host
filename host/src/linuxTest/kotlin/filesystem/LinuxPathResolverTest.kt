/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem

import arrow.core.getOrElse
import arrow.core.right
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.tableOf
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.linux.fdresource.LinuxFileSystemState
import at.released.weh.filesystem.linux.native.ResolveModeFlag.RESOLVE_BENEATH
import at.released.weh.filesystem.linux.native.ResolveModeFlag.RESOLVE_NO_MAGICLINKS
import at.released.weh.filesystem.linux.native.linuxStatFd
import at.released.weh.filesystem.model.Filetype.REGULAR_FILE
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.toResolveRelativePathErrors
import at.released.weh.filesystem.test.fixtures.stdio.TestStandardInputOutput
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import kotlin.test.Test
import kotlin.test.fail

class LinuxPathResolverTest : BaseFileSystemIntegrationTest() {
    @Test
    fun file_opens_reject_magic_links_in_both_modes() {
        tableOf("unrestricted", "expectedFlags")
            .row(false, setOf(RESOLVE_BENEATH, RESOLVE_NO_MAGICLINKS))
            .row(true, setOf(RESOLVE_NO_MAGICLINKS))
            .forAll { unrestricted, expectedFlags ->
                fileSystemState(unrestricted).use { state ->
                    val flags = state.pathResolver.withOpenPath(
                        "file".toVirtualPath(),
                        tempFolderDirectoryFd,
                    ) { _, _, resolveFlags -> resolveFlags.right() }.getOrElse { fail(it.message) }

                    // Only restricted opens also confine the lookup to the base directory.
                    assertThat(flags).isEqualTo(expectedFlags)
                }
            }
    }

    @Test
    fun direct_lookups_reuse_the_base_descriptor() {
        tableOf("unrestricted", "path", "followSymlinks")
            .row(false, "file", false)
            .row(false, "./file", false)
            .row(true, "sub/file", false)
            .row(true, "sub/file", true)
            .forAll { unrestricted, name, followSymlinks ->
                fileSystemState(unrestricted).use { state ->
                    val base = state.baseDirectoryResolver.getBaseDirectory(tempFolderDirectoryFd)
                        .getOrElse { fail(it.message) }
                    state.pathResolver.withPath(
                        name.toVirtualPath(),
                        tempFolderDirectoryFd,
                        followSymlinks,
                        ResolvePathError::toResolveRelativePathErrors,
                        onPath = { fd, path, nativeFollowSymlinks ->
                            // These paths do not exist. Only the final syscall should look them up.
                            assertThat(fd).isEqualTo(base.nativeFd)
                            assertThat(path.kString).isEqualTo(name)
                            assertThat(nativeFollowSymlinks).isEqualTo(followSymlinks)
                            Unit.right()
                        },
                        onResolvedFd = { fail("Unexpected lookup of $name") },
                    ).getOrElse { fail(it.message) }
                }
            }
    }

    @Test
    fun restricted_lookup_follows_the_link_only_once() {
        tempFolder.createTestFile("file", "content")
        tempFolder.createTestSymlink("file", "link")
        fileSystemState(unrestricted = false).use { state ->
            val stat = state.pathResolver.withPath(
                "link".toVirtualPath(),
                tempFolderDirectoryFd,
                followSymlinks = true,
                errorMapper = ResolvePathError::toResolveRelativePathErrors,
                onPath = { _, _, _ -> fail("Expected a resolved descriptor for the link target") },
                onResolvedFd = ::linuxStatFd,
            ).getOrElse { fail(it.message) }

            // openat2 already followed the link. The descriptor must identify its target.
            assertThat(stat.type).isEqualTo(REGULAR_FILE)
        }
    }

    private fun fileSystemState(unrestricted: Boolean) = LinuxFileSystemState.create(
        stdio = TestStandardInputOutput(),
        currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(tempFolder.path().toString()),
        preopenedDirectories = emptyList(),
        isRootAccessAllowed = unrestricted,
    )
}
