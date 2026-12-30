/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.stat

import arrow.core.getOrElse
import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import at.released.weh.filesystem.model.Filetype.SYMBOLIC_LINK
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.op.stat.StatFdTest.Companion.directoryAttributesLooksCorrect
import at.released.weh.filesystem.op.stat.StatFdTest.Companion.fileAttributesLooksCorrect
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_FILE
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import kotlin.test.Test
import kotlin.test.fail
import kotlin.time.Clock

class StatTest : BaseFileSystemIntegrationTest() {
    @Test
    fun stat_without_following_a_symlink_should_report_the_utf8_size_of_its_target_path() {
        val target = "dir/файл.txt"
        val link = "link".toVirtualPath()
        tempFolder.createTestSymlink(target, "link", SYMLINK_TO_FILE)
        createTestFileSystem().use { fs ->
            val base = tempFolderDirectoryFd
            val path = fs.execute(ReadLink, ReadLink(link, base)).getOrElse { fail(it.message) }
            val stat = fs.execute(Stat, Stat(link, base, followSymlinks = false)).getOrElse { fail(it.message) }

            // Even with a missing target, the size must cover the full path returned by readlink.
            assertThat(path.toString()).isEqualTo(target)
            assertThat(stat).all {
                prop(StructStat::type).isEqualTo(SYMBOLIC_LINK)
                prop(StructStat::size).isEqualTo(path.utf8SizeBytes.toLong())
            }
        }
    }

    @Test
    fun statfd_file_success_case() {
        val currentTimeMillis = Clock.System.now().toEpochMilliseconds()
        val testFile = tempFolder.createTestFile(size = 100)
        createTestFileSystem().use { fs ->
            val statRequest = Stat(testFile.name.toVirtualPath(), tempFolderDirectoryFd, true)
            val stat: StructStat = fs.execute(Stat, statRequest).getOrElse { fail("Stat() failed: $it") }
            assertThat(stat).fileAttributesLooksCorrect(currentTimeMillis)
        }
    }

    @Test
    fun statfd_directory_success_case() {
        val currentTimeMillis = Clock.System.now().toEpochMilliseconds()
        val tempDirectory = tempFolder.createTestDirectory()
        createTestFileSystem().use { fs ->
            val statRequest = Stat(tempDirectory.name.toVirtualPath(), tempFolderDirectoryFd, true)
            val stat: StructStat = fs.execute(Stat, statRequest).getOrElse { fail("Stat() failed: $it") }
            assertThat(stat).directoryAttributesLooksCorrect(currentTimeMillis)
        }
    }
}
