/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.testutil

import arrow.core.Either
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.tempfolder.sync.TempDirectory
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.model.FileSystemErrno.NOTCAPABLE
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY

/**
 * Creates a file system with only `root/` exposed to the guest.
 * [prepare] runs in the host's temporary directory after this layout is created
 * and before the file system is opened.
 *
 * ```
 * tempFolder/
 * ├── root/
 * │   ├── file
 * │   └── outside-dir-link -> ../outside/
 * └── outside/
 *     ├── file
 *     └── empty/
 * ```
 */
internal fun BaseFileSystemIntegrationTest.restrictedFileSystem(
    prepare: TempDirectory<*>.() -> Unit = {},
): FileSystem = with(tempFolder) {
    val root = createTestDirectory("root")
    createTestDirectory("outside/empty")
    createTestFile(testfilePath = "outside/file", content = "outside")
    createTestFile(testfilePath = "root/file", content = "inside")
    createTestSymlink(
        oldPath = "../outside",
        newPath = "root/outside-dir-link",
        type = SYMLINK_TO_DIRECTORY,
    )
    prepare()
    createTestFileSystem(root)
}

internal fun FileSystem.assertOpenDenied(path: String) {
    val request = Open(path.toVirtualPath(), tempFolderDirectoryFd, openFlags = O_RDONLY, fdFlags = 0)
    execute(Open, request).assertNotCapable()
}

internal fun FileSystem.assertRenameDenied(from: String, to: String) {
    val base = tempFolderDirectoryFd
    execute(Rename, Rename(base, from.toVirtualPath(), base, to.toVirtualPath())).assertNotCapable()
}

internal fun FileSystem.assertHardlinkDenied(source: String, target: String, followSymlinks: Boolean = false) {
    val base = tempFolderDirectoryFd
    val request = Hardlink(base, source.toVirtualPath(), base, target.toVirtualPath(), followSymlinks)
    execute(Hardlink, request).assertNotCapable()
}

internal fun Either<FileSystemOperationError, *>.assertNotCapable() {
    assertThat(leftOrNull()?.errno).isEqualTo(NOTCAPABLE)
}
