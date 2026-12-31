/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.rename

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.model.FileSystemErrno.NOTSUP
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_DIRECTORY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDWR
import at.released.weh.filesystem.op.readdir.ReadDirFd
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition.Cookie
import at.released.weh.filesystem.op.settimestamp.SetTimestampFd
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_MTIME_NS
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.stat.StatFd
import at.released.weh.filesystem.op.stat.timeNanos
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isDirectory
import at.released.weh.test.filesystem.assertions.isNotExists
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.JVM_ON_WINDOWS
import at.released.weh.test.ignore.annotations.dynamic.isCurrentSystem
import kotlin.test.Test
import kotlin.test.fail

class JvmRenameTest : BaseFileSystemIntegrationTest() {
    @Test
    fun renaming_a_directory_should_resume_the_listing_at_its_new_path() {
        val source = tempFolder.createTestDirectory("source").name.toVirtualPath()
        tempFolder.createTestFile("source/child")
        val base = tempFolderDirectoryFd
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open(source, base, O_DIRECTORY, 0)).getOrElse { fail(it.message) }
            val parent = fs.execute(ReadDirFd, ReadDirFd(fd)).getOrElse { fail(it.message) }
                .use { it.take(2).last() }
            val rename = Rename(base, source, base, "moved".toVirtualPath())
            fs.execute(Rename, rename).getOrElse { fail(it.message) }

            // NIO must read the child's attributes relative to the new directory name.
            val resumed = fs.execute(ReadDirFd, ReadDirFd(fd, Cookie(parent.cookie))).getOrElse { fail(it.message) }
            assertThat(resumed.use { it.single().name }).isEqualTo("child")
        }
    }

    @Test
    fun replacing_an_open_file_should_keep_metadata_operations_on_the_right_file() {
        if (JVM_ON_WINDOWS.isCurrentSystem()) {
            // The Windows provider can deny replacement while the destination is open.
            return
        }

        val source = tempFolder.createTestFile("source", "new").name.toVirtualPath()
        val target = tempFolder.createTestFile("target", "old").name.toVirtualPath()
        val base = tempFolderDirectoryFd

        createTestFileSystem().use { fs ->
            val sourceFd = fs.execute(Open, Open(source, base, O_RDWR, 0)).getOrElse { fail(it.message) }
            val targetFds = List(2) {
                fs.execute(Open, Open(target, base, O_RDWR, 0)).getOrElse { fail(it.message) }
            }
            fs.execute(Rename, Rename(base, source, base, target)).getOrElse { fail(it.message) }

            // The moved file's descriptor can update metadata at the new name.
            fs.execute(SetTimestampFd, SetTimestampFd(sourceFd, null, TEST_MTIME_NS)).getOrElse { fail(it.message) }

            // Descriptors for the displaced file must never use the replacement's name.
            for (fd in targetFds) {
                assertThat(fs.execute(StatFd, StatFd(fd)).leftOrNull()?.errno).isEqualTo(NOENT)
                val update = fs.execute(SetTimestampFd, SetTimestampFd(fd, null, TEST_MTIME_NS / 2))
                assertThat(update.leftOrNull()?.errno).isEqualTo(NOENT)
            }
            val replacement = fs.execute(Stat, Stat(target, base)).getOrElse { fail(it.message) }
            assertThat(replacement.modificationTime.timeNanos).isEqualTo(TEST_MTIME_NS)
        }
    }

    @Test
    fun replacing_an_open_directory_should_update_descriptors_only_after_success() {
        val source = tempFolder.createTestDirectory("source")
        val target = tempFolder.createTestDirectory("target")
        tempFolder.createTestFile("source/child", "new")
        val base = tempFolderDirectoryFd
        val oldPath = source.name.toVirtualPath()
        val newPath = target.name.toVirtualPath()

        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open(newPath, base, O_DIRECTORY, 0)).getOrElse { fail(it.message) }
            val result = fs.execute(Rename, Rename(base, oldPath, base, newPath))
            if (result.leftOrNull()?.errno == NOTSUP) {
                // A provider that cannot replace a directory leaves the old descriptor and names usable.
                fs.execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }
                assertThat(target).isDirectory()
                assertThat(tempFolder.readFileContentToString("source/child")).isEqualTo("new")
            } else {
                result.getOrElse { fail(it.message) }
                assertThat(fs.execute(StatFd, StatFd(fd)).leftOrNull()?.errno).isEqualTo(NOENT)
                assertThat(source).isNotExists()
                assertThat(tempFolder.readFileContentToString("target/child")).isEqualTo("new")
            }
        }
    }
}
