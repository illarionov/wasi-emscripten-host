/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.common

import arrow.core.Either
import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isIn
import assertk.assertions.isTrue
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.model.FileSystemErrno.ACCES
import at.released.weh.filesystem.model.FileSystemErrno.IO
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.op.unlink.UnlinkFile
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isNotExists
import at.released.weh.test.filesystem.assertions.mode.isReadOnly
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.JVM_ON_WINDOWS
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.MINGW
import at.released.weh.test.ignore.annotations.dynamic.isCurrentSystem
import kotlin.test.Test
import kotlin.test.fail

class ReadOnlyFileTest : BaseFileSystemIntegrationTest() {
    private val base = tempFolderDirectoryFd
    private val source = "source".toVirtualPath()
    private val target = "target".toVirtualPath()

    @Test
    fun failed_rename_on_windows_should_preserve_the_read_only_destination() {
        if (!MINGW.isCurrentSystem() && !JVM_ON_WINDOWS.isCurrentSystem()) return

        tempFolder.createTestFile("source", "new")
        tempFolder.createTestFile("target", "old")
        withReadOnlyFile("target") {
            createTestFileSystem().use { fs ->
                // Keep the destination open so Windows rejects replacement.
                fs.execute(Open, Open(target, base, O_RDONLY, 0)).getOrElse { fail(it.message) }
                assertThat(fs.execute(Rename, Rename(base, source, base, target)).isLeft()).isTrue()
            }
            // Both names and their contents survive the failed rename.
            assertThat(tempFolder.readFileContentToString("target")).isEqualTo("old")
            assertThat(tempFolder.readFileContentToString("source")).isEqualTo("new")
        }
    }

    @Test
    fun replacing_a_read_only_file_should_preserve_attributes_on_the_other_link() {
        tempFolder.createTestFile("source", "new")
        createTestFileSystem().use { fs ->
            fs.createLinkedTarget()
            withReadOnlyFile("other") {
                val result = fs.execute(Rename, Rename(base, source, base, target))
                if (result is Either.Left && JVM_ON_WINDOWS.isCurrentSystem()) {
                    // The Windows NIO provider can refuse to replace a read-only destination.
                    assertThat(result.value.errno).isIn(ACCES, IO)
                    assertThat(tempFolder.readFileContentToString("source")).isEqualTo("new")
                    assertThat(tempFolder.readFileContentToString("target")).isEqualTo("old")
                } else {
                    result.getOrElse { fail(it.message) }
                    assertThat(tempFolder.path("source")).isNotExists()
                    assertThat(tempFolder.readFileContentToString("target")).isEqualTo("new")
                }
                // The second link must still refer to the original file.
                assertThat(tempFolder.readFileContentToString("other")).isEqualTo("old")
            }
        }
    }

    @Test
    fun unlinking_a_read_only_file_should_preserve_attributes_on_the_other_link() {
        createTestFileSystem().use { fs ->
            fs.createLinkedTarget()
            withReadOnlyFile("other") {
                val result = fs.execute(UnlinkFile, UnlinkFile(target, base))
                if (result is Either.Left && JVM_ON_WINDOWS.isCurrentSystem()) {
                    // Files.delete can fail when the DOS read-only attribute is set.
                    assertThat(result.value.errno).isEqualTo(IO)
                    assertThat(tempFolder.readFileContentToString("target")).isEqualTo("old")
                } else {
                    result.getOrElse { fail(it.message) }
                    assertThat(tempFolder.path("target")).isNotExists()
                }
                // Removing one name must preserve the file behind the other link.
                assertThat(tempFolder.readFileContentToString("other")).isEqualTo("old")
            }
        }
    }

    private fun FileSystem.createLinkedTarget() {
        tempFolder.createTestFile("target", "old")
        val link = Hardlink(base, target, base, "other".toVirtualPath(), false)
        execute(Hardlink, link).getOrElse { fail(it.message) }
    }

    private inline fun withReadOnlyFile(name: String, block: () -> Unit) {
        val path = tempFolder.path(name)
        path.isReadOnly = true
        try {
            block()
            // The surviving name must still refer to a read-only file.
            assertThat(path.isReadOnly).isTrue()
        } finally {
            path.isReadOnly = false
        }
    }
}
