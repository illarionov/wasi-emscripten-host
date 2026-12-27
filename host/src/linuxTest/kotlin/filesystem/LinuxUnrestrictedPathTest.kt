/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem

import arrow.core.getOrElse
import assertk.all
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import assertk.tableOf
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.model.BaseDirectory.CurrentWorkingDirectory
import at.released.weh.filesystem.model.FileModeFlag.S_IRWXU
import at.released.weh.filesystem.model.FileSystemErrno.EXIST
import at.released.weh.filesystem.model.FileSystemErrno.NOENT
import at.released.weh.filesystem.model.FileSystemErrno.NOTDIR
import at.released.weh.filesystem.model.FileSystemErrno.PERM
import at.released.weh.filesystem.op.checkaccess.CheckAccess
import at.released.weh.filesystem.op.chmod.Chmod
import at.released.weh.filesystem.op.chown.Chown
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.settimestamp.SetTimestamp
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_MTIME_NS
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.op.stat.timeNanos
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.getDefaultTestEngine
import at.released.weh.filesystem.testutil.path
import kotlin.test.Test
import kotlin.test.fail

class LinuxUnrestrictedPathTest : BaseFileSystemIntegrationTest() {
    @Test
    fun hardlink_follows_the_source_symlink_only_when_requested() {
        tempFolder.createTestFile("file", "content")
        unrestrictedFileSystem().use { fs ->
            val base = CurrentWorkingDirectory
            val source = "sub/link".toVirtualPath()
            tableOf("followSymlinks", "destination")
                .row(true, "linked-file")
                .row(false, "linked-symlink")
                .forAll { followSymlinks, destination ->
                    val target = destination.toVirtualPath()
                    val request = Hardlink(base, source, base, target, followSymlinks)
                    fs.execute(Hardlink, request).getOrElse { fail(it.message) }

                    // Inspect the new entry itself to distinguish the symlink from the file it points to.
                    val original = fs.execute(Stat, Stat(source, followSymlinks = followSymlinks))
                        .getOrElse { fail(it.message) }
                    val linked = fs.execute(Stat, Stat(target, followSymlinks = false)).getOrElse { fail(it.message) }
                    assertThat(linked.inode).isEqualTo(original.inode)
                }
        }
    }

    @Test
    fun hardlink_with_follow_preserves_lookup_errors() {
        tempFolder.createTestFile("file", "content")
        unrestrictedFileSystem().use { fs ->
            val base = CurrentWorkingDirectory
            tableOf("source", "destination", "errno")
                .row("missing", "new", NOENT)
                .row("sub/link", "sub/link", EXIST)
                .row("sub", "new", PERM)
                .row("sub/", "new", PERM)
                .row("sub/link/", "new", NOTDIR)
                .forAll { source, destination, errno ->
                    val request = Hardlink(base, source.toVirtualPath(), base, destination.toVirtualPath(), true)
                    // The source must resolve to a file and the destination must be unused.
                    assertThat(fs.execute(Hardlink, request).leftOrNull()?.errno).isEqualTo(errno)
                }
        }
    }

    @Test
    fun metadata_operations_follow_a_link_outside_the_working_directory() {
        tempFolder.createTestFile("file", "content")
        unrestrictedFileSystem().use { fs ->
            val link = "sub/link".toVirtualPath()
            val update = SetTimestamp(
                link,
                atimeNanoseconds = null,
                mtimeNanoseconds = TEST_MTIME_NS,
                followSymlinks = true,
            )
            fs.execute(CheckAccess, CheckAccess(link, mode = emptySet())).getOrElse { fail(it.message) }
            fs.execute(Chmod, Chmod(link, mode = S_IRWXU)).getOrElse { fail(it.message) }
            fs.execute(Chown, Chown(link, owner = -1, group = -1)).getOrElse { fail(it.message) }
            fs.execute(SetTimestamp, update).getOrElse { fail(it.message) }

            // The link and the original path must identify the same updated file.
            val stat = fs.execute(Stat, Stat(link)).getOrElse { fail(it.message) }
            val file = fs.execute(Stat, Stat("../file".toVirtualPath())).getOrElse { fail(it.message) }
            assertThat(file).all {
                prop(StructStat::inode).isEqualTo(stat.inode)
                prop(StructStat::mode).isEqualTo(S_IRWXU)
                prop("mtime") { it.modificationTime.timeNanos }.isEqualTo(TEST_MTIME_NS)
            }
        }
    }

    @Test
    fun following_a_dangling_link_requires_an_existing_target() {
        unrestrictedFileSystem().use { fs ->
            val link = "sub/link".toVirtualPath()
            // The choice of credentials must preserve the requested symlink policy.
            for (effective in listOf(false, true)) {
                val check = CheckAccess(link, mode = emptySet(), useEffectiveUserId = effective)
                assertThat(fs.execute(CheckAccess, check).leftOrNull()?.errno).isEqualTo(NOENT)
                val linkCheck = CheckAccess(
                    link,
                    mode = emptySet(),
                    useEffectiveUserId = effective,
                    followSymlinks = false,
                )
                fs.execute(CheckAccess, linkCheck).getOrElse { fail(it.message) }
            }

            // A no-op ownership change must still resolve the target.
            val chown = Chown(link, owner = -1, group = -1)
            assertThat(fs.execute(Chown, chown).leftOrNull()?.errno).isEqualTo(NOENT)

            // Omitting both timestamps still requires a lookup with the requested symlink policy.
            val update = SetTimestamp(link, atimeNanoseconds = null, mtimeNanoseconds = null, followSymlinks = true)
            assertThat(fs.execute(SetTimestamp, update).leftOrNull()?.errno).isEqualTo(NOENT)
            val noFollow = SetTimestamp(link, atimeNanoseconds = null, mtimeNanoseconds = null, followSymlinks = false)
            fs.execute(SetTimestamp, noFollow).getOrElse { fail(it.message) }
        }
    }

    private fun unrestrictedFileSystem(): FileSystem {
        tempFolder.createTestDirectory("root/sub")
        tempFolder.createTestSymlink("../../file", "root/sub/link")
        return DefaultTestFileSystem(engine = getDefaultTestEngine()) {
            unrestricted = true
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(tempFolder.path("root").toString())
        }
    }
}
