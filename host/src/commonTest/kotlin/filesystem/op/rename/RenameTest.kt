/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.rename

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isIn
import assertk.assertions.isNotNull
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.model.FileSystemErrno.ISDIR
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.fdattributes.FdAttributes
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.filesystem.op.settimestamp.SetTimestampFd
import at.released.weh.filesystem.op.settimestamp.SetTimestampTestFixtures.TEST_MTIME_NS
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.stat.StatFd
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.op.stat.timeNanos
import at.released.weh.filesystem.op.unlink.UnlinkFile
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.DefaultTestFileSystem
import at.released.weh.filesystem.testutil.SymlinkType.SYMLINK_TO_DIRECTORY
import at.released.weh.filesystem.testutil.TEST_CONTENT
import at.released.weh.filesystem.testutil.TEST_FILE_NAME
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.getDefaultTestEngine
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isDirectory
import at.released.weh.test.filesystem.assertions.isExists
import at.released.weh.test.filesystem.assertions.isNotExists
import at.released.weh.test.filesystem.assertions.isRegularFile
import at.released.weh.test.ignore.annotations.IgnoreMingw
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.JVM_ON_WINDOWS
import at.released.weh.test.ignore.annotations.dynamic.DynamicIgnoreTarget.MINGW
import at.released.weh.test.ignore.annotations.dynamic.isCurrentSystem
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.fail

class RenameTest : BaseFileSystemIntegrationTest() {
    @Test
    public fun rename_file_success_case() {
        val testFilePath = tempFolder.createTestFile(TEST_FILE_NAME, TEST_CONTENT)
        val newName = "новое-🌱.txt"

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    TEST_FILE_NAME.toVirtualPath(),
                    tempFolderDirectoryFd,
                    newName.toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename file: $it") }
        }
        val newFileContent = tempFolder.readFileContentToString(newName)

        assertThat(newFileContent).isEqualTo(TEST_CONTENT)
        assertThat(testFilePath).isNotExists()
    }

    @Test
    fun renaming_a_file_should_preserve_metadata_access_through_all_open_descriptors() {
        tempFolder.createTestFile("file", "inside")
        tempFolder.createTestFile("replacement", "new")
        val base = tempFolderDirectoryFd
        val name = "file".toVirtualPath()

        createTestFileSystem().use { fs ->
            val descriptors = List(2) {
                fs.execute(Open, Open(name, base, OpenFileFlag.O_RDWR, 0)).getOrElse { fail(it.message) }
            }
            fs.execute(Rename, Rename(base, name, base, "moved".toVirtualPath())).getOrElse { fail(it.message) }
            fs.execute(Rename, Rename(base, "replacement".toVirtualPath(), base, name)).getOrElse { fail(it.message) }

            // A timestamp set through the second descriptor must be visible through the first and the new name.
            val update = SetTimestampFd(descriptors.last(), null, TEST_MTIME_NS)
            fs.execute(SetTimestampFd, update).getOrElse { fail(it.message) }
            val first = fs.execute(StatFd, StatFd(descriptors.first())).getOrElse { fail(it.message) }
            val moved = fs.execute(Stat, Stat("moved".toVirtualPath(), base)).getOrElse { fail(it.message) }
            assertThat(first.modificationTime.timeNanos).isEqualTo(TEST_MTIME_NS)
            assertThat(moved.modificationTime.timeNanos).isEqualTo(TEST_MTIME_NS)
        }
    }

    @Test
    fun renaming_a_parent_directory_should_keep_nested_descriptors_usable() {
        tempFolder.createTestDirectory("parent/sub")
        tempFolder.createTestFile("parent/sub/file", "inside")
        val base = tempFolderDirectoryFd

        createTestFileSystem().use { fs ->
            val directory = Open("parent/sub".toVirtualPath(), base, OpenFileFlag.O_DIRECTORY, 0)
            val dirFd = fs.execute(Open, directory).getOrElse { fail(it.message) }
            val file = Open("file".toVirtualPath(), DirectoryFd(dirFd), OpenFileFlag.O_RDONLY, 0)
            val fd = fs.execute(Open, file).getOrElse { fail(it.message) }
            val move = Rename(base, "parent".toVirtualPath(), base, "moved".toVirtualPath())
            val result = fs.execute(Rename, move)
            if (result.isLeft() && (MINGW.isCurrentSystem() || JVM_ON_WINDOWS.isCurrentSystem())) {
                // Windows can deny a directory rename while a file in its subtree is open.
                assertThat(result.leftOrNull()?.errno).isEqualTo(FileSystemErrno.ACCES)
                assertThat(tempFolder.path("parent/sub/file")).isRegularFile()
                assertThat(tempFolder.path("moved")).isNotExists()
            } else {
                result.onLeft { fail(it.message) }
            }

            // Both descriptors must remain usable whether the move succeeded or was denied.
            val relative = Stat("file".toVirtualPath(), DirectoryFd(dirFd))
            assertThat(fs.execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }.size).isEqualTo(6L)
            assertThat(fs.execute(Stat, relative).getOrElse { fail(it.message) }.size).isEqualTo(6L)

            if (result.isLeft()) {
                // Closing the nested handles must allow the same move to succeed.
                fs.execute(CloseFd, CloseFd(fd)).getOrElse { fail(it.message) }
                fs.execute(CloseFd, CloseFd(dirFd)).getOrElse { fail(it.message) }
                fs.execute(Rename, move).getOrElse { fail(it.message) }
            }
            assertThat(tempFolder.path("parent")).isNotExists()
            assertThat(tempFolder.readFileContentToString("moved/sub/file")).isEqualTo("inside")
        }
    }

    @Test
    fun renaming_one_hard_link_over_another_should_preserve_both_names() {
        val original = tempFolder.createTestFile("file", "inside")
        val base = tempFolderDirectoryFd
        val file = original.name.toVirtualPath()
        val other = "other".toVirtualPath()

        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open(file, base, OpenFileFlag.O_RDONLY, 0)).getOrElse { fail(it.message) }
            fs.execute(Hardlink, Hardlink(base, file, base, other, false)).getOrElse { fail(it.message) }
            val otherFd = fs.execute(Open, Open(other, base, OpenFileFlag.O_RDONLY, 0)).getOrElse { fail(it.message) }
            fs.execute(Rename, Rename(base, file, base, other)).getOrElse { fail(it.message) }

            // Both names already refer to the same file, so rename keeps the names and their descriptors usable.
            assertThat(original).isRegularFile()
            assertThat(tempFolder.path("other")).isRegularFile()
            assertThat(fs.execute(StatFd, StatFd(otherFd)).getOrElse { fail(it.message) }.size).isEqualTo(6L)

            // Removing the other link must leave the original name and its descriptor usable.
            fs.execute(CloseFd, CloseFd(otherFd)).getOrElse { fail(it.message) }
            fs.execute(UnlinkFile, UnlinkFile(other, base)).getOrElse { fail(it.message) }
            assertThat(tempFolder.readFileContentToString("file")).isEqualTo("inside")
            assertThat(fs.execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }.size).isEqualTo(6L)
        }
    }

    @Test
    fun renaming_a_symlink_over_another_to_the_same_file_should_replace_the_destination() {
        tempFolder.createTestFile("file", "inside")
        val source = tempFolder.createTestSymlink("file", "first")
        val target = tempFolder.createTestSymlink("file", "second")
        val base = tempFolderDirectoryFd

        createTestFileSystem().use { fs ->
            val move = Rename(base, source.name.toVirtualPath(), base, target.name.toVirtualPath())
            fs.execute(Rename, move).getOrElse { fail(it.message) }
        }

        // The links are distinct entries even though they resolve to the same file.
        assertThat(source).isNotExists()
        assertThat(tempFolder.readFileContentToString(target.name)).isEqualTo("inside")
    }

    @Test
    fun unrestricted_rename_through_a_directory_symlink_should_preserve_the_open_descriptor() {
        tempFolder.createTestDirectory("dir")
        tempFolder.createTestFile("dir/file", "inside")
        tempFolder.createTestSymlink("dir", "alias", SYMLINK_TO_DIRECTORY)
        val base = tempFolderDirectoryFd

        DefaultTestFileSystem(engine = getDefaultTestEngine()) {
            unrestricted = true
            currentWorkingDirectory = CurrentWorkingDirectoryConfig.Path(tempFolder.absolutePath().asString())
        }.use { fs ->
            val open = Open("dir/file".toVirtualPath(), base, OpenFileFlag.O_RDONLY, 0)
            val fd = fs.execute(Open, open).getOrElse { fail(it.message) }
            val move = Rename(base, "alias/file".toVirtualPath(), base, "moved".toVirtualPath())
            fs.execute(Rename, move).getOrElse { fail(it.message) }

            // Moving alias/file must move dir/file and preserve the open descriptor.
            assertThat(tempFolder.path("dir/file")).isNotExists()
            assertThat(tempFolder.readFileContentToString("moved")).isEqualTo("inside")
            assertThat(fs.execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }.size).isEqualTo(6L)
        }
    }

    @Test
    fun renaming_an_open_file_to_itself_should_preserve_the_file() {
        val path = tempFolder.createTestFile(TEST_FILE_NAME, TEST_CONTENT).name.toVirtualPath()
        val base = tempFolderDirectoryFd
        createTestFileSystem().use { fs ->
            val fd = fs.execute(Open, Open(path, base, OpenFileFlag.O_RDONLY, 0)).getOrElse { fail(it.message) }
            val before = fs.execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }
            fs.execute(Rename, Rename(base, path, base, path)).getOrElse { fail(it.message) }
            val after = fs.execute(StatFd, StatFd(fd)).getOrElse { fail(it.message) }

            // The open descriptor must still expose the original metadata.
            assertThat(after).isEqualTo(before)
        }

        assertThat(tempFolder.readFileContentToString(TEST_FILE_NAME)).isEqualTo(TEST_CONTENT)
    }

    @Test
    public fun rename_file_to_existing_file_should_rewrite_file() {
        val srcFilePath = tempFolder.createTestFile()
        val dstFilePath = tempFolder.createTestFile("dstFile.txt", "To be removed content")

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcFilePath.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstFilePath.name.toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename file: $it") }
        }

        val dstFileContent = tempFolder.readFileContentToString(dstFilePath.name)

        assertThat(dstFileContent).isEqualTo(TEST_CONTENT)
        assertThat(srcFilePath).isNotExists()
    }

    @Test
    public fun rename_file_to_existing_directory_should_fail() {
        val testFilePath = tempFolder.createTestFile()
        val testDstDirectory = tempFolder.createTestDirectory("testDirectory")

        val errNo = createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    testFilePath.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    testDstDirectory.name.toVirtualPath(),
                ),
            ).fold(ifLeft = { it.errno }, ifRight = { FileSystemErrno.SUCCESS })
        }

        assertThat(errNo).isEqualTo(ISDIR)
    }

    @Test
    public fun renamed_opened_file_should_be_readable() {
        val testFilePath = tempFolder.createTestFile()
        val testDstFile = tempFolder.path("dstfile.txt")

        createTestFileSystem().use { fileSystem ->
            val openedTestFile = fileSystem.execute(
                Open,
                Open(testFilePath.name.toVirtualPath(), tempFolderDirectoryFd, OpenFileFlag.O_RDONLY, 0),
            ).getOrElse { fail("Can not open test file") }

            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    testFilePath.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    testDstFile.name.toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename file: $it") }

            val bbuf = FileSystemByteBuffer(ByteArray(100))

            val readBytes = fileSystem.execute(
                ReadFd,
                ReadFd(openedTestFile, listOf(bbuf), ReadWriteStrategy.CurrentPosition),
            ).getOrElse { fail("Can not read renamed file: $it") }
            val encodedTestContent: Int = TEST_CONTENT.encodeToByteArray().size

            assertThat(testFilePath).isNotExists()
            assertThat(readBytes.toInt()).isEqualTo(encodedTestContent)

            fileSystem.execute(
                FdAttributes,
                FdAttributes(openedTestFile),
            ).onLeft { fail("Can not get attributes of renamed file: $it") }
        }
    }

    @Test
    @IgnoreMingw // The native Windows backend can refuse to replace an open file.
    fun replacing_an_open_file_should_keep_the_old_descriptor_readable() {
        val srcFile = tempFolder.createTestFile()
        val oldContent = "dstContent"
        val dstFile = tempFolder.createTestFile("dstfile.txt", oldContent)

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Open,
                Open(srcFile.name.toVirtualPath(), tempFolderDirectoryFd, OpenFileFlag.O_RDONLY, 0),
            ).getOrElse { fail("Can not open source file") }
            val openedDstFile = fileSystem.execute(
                Open,
                Open(dstFile.name.toVirtualPath(), tempFolderDirectoryFd, OpenFileFlag.O_RDONLY, FD_APPEND),
            ).getOrElse { fail("Can not open destination file") }

            val result = fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcFile.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstFile.name.toVirtualPath(),
                ),
            )
            if (result.isLeft() && JVM_ON_WINDOWS.isCurrentSystem()) {
                // Windows can refuse to replace a file while another handle is open.
                assertThat(result.leftOrNull()?.errno).isIn(FileSystemErrno.ACCES, FileSystemErrno.IO)
                assertThat(tempFolder.readFileContentToString(srcFile.name)).isEqualTo(TEST_CONTENT)
                assertThat(tempFolder.readFileContentToString(dstFile.name)).isEqualTo(oldContent)
            } else {
                result.onLeft { fail("Can not rename file: $it") }
                assertThat(srcFile).isNotExists()
                assertThat(tempFolder.readFileContentToString(dstFile.name)).isEqualTo(TEST_CONTENT)
            }

            val bbuf = FileSystemByteBuffer(ByteArray(oldContent.encodeToByteArray().size))

            val readBytes: ULong = fileSystem.execute(
                ReadFd,
                ReadFd(openedDstFile, listOf(bbuf), ReadWriteStrategy.CurrentPosition),
            ).getOrElse { fail("Can not read renamed file: $it") }

            // The original descriptor still reads the old bytes.
            assertThat(bbuf.array.decodeToString(endIndex = readBytes.toInt())).isEqualTo(oldContent)

            val fdAttributes = fileSystem.execute(
                FdAttributes,
                FdAttributes(openedDstFile),
            ).getOrElse { fail("Can not get attributes of renamed file: $it") }
            assertThat(fdAttributes.flags).isEqualTo(FD_APPEND)
        }
    }

    @Test
    public fun rename_directory_success_case() {
        val srcDirectory = tempFolder.createTestDirectory("testdirectory")
        val dstDirectory = tempFolder.path("dstDirectory")

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcDirectory.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstDirectory.name.toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename directory: $it") }
        }

        assertThat(dstDirectory).isDirectory()
        assertThat(srcDirectory).isNotExists()
    }

    @Test
    public fun rename_nonempty_directory_may_succeed() {
        val srcDirectory = tempFolder.createTestDirectory("testdirectory")
        tempFolder.createTestFile("testdirectory/testfile.txt")
        val dstDirectory = tempFolder.path("dstDirectory")

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcDirectory.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstDirectory.name.toVirtualPath(),
                ),
            )
        }.onLeft { fail("Can not rename non-empty directory: $it") }

        assertThat(dstDirectory).isDirectory()
        assertThat(Path(dstDirectory, "testfile.txt")).isRegularFile()
    }

    @Test
    public fun rename_to_own_subdirectory_preserves_both_paths() {
        tempFolder.createTestDirectory("source")
        val target = tempFolder.createTestDirectory("source/target")
        tempFolder.createTestFile("source/data.txt", TEST_CONTENT)

        val error = createTestFileSystem().use { fs ->
            fs.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    "source".toVirtualPath(),
                    tempFolderDirectoryFd,
                    "source/target".toVirtualPath(),
                ),
            ).leftOrNull()
        }

        // Moving a directory into itself must leave the destination and the source contents intact.
        assertThat(error).isNotNull()
        assertThat(target).isDirectory()
        assertThat(tempFolder.readFileContentToString("source/data.txt")).isEqualTo(TEST_CONTENT)
    }

    @Test
    public fun rename_directory_to_itself_preserves_contents() {
        val directory = tempFolder.createTestDirectory("source")
        tempFolder.createTestFile("source/data.txt", TEST_CONTENT)
        val path = directory.name.toVirtualPath()

        createTestFileSystem().use { fs ->
            fs.execute(Rename, Rename(tempFolderDirectoryFd, path, tempFolderDirectoryFd, path))
                .onLeft { fail("Can not rename directory to itself: $it") }
        }

        assertThat(tempFolder.readFileContentToString("source/data.txt")).isEqualTo(TEST_CONTENT)
    }

    @Test
    public fun rename_directory_to_empty_directory_requires_provider_support() {
        val srcDirectory = tempFolder.createTestDirectory("testdirectory")
        tempFolder.createTestFile("testdirectory/testfile.txt")
        val dstDirectory = tempFolder.createTestDirectory("dstDirectory")

        val result = createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcDirectory.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstDirectory.name.toVirtualPath(),
                ),
            )
        }

        assertThat(dstDirectory).isDirectory()
        if (result.leftOrNull()?.errno == FileSystemErrno.NOTSUP) {
            assertThat(Path(srcDirectory, "testfile.txt")).isRegularFile()
            assertThat(Path(dstDirectory, "testfile.txt")).isNotExists()
        } else {
            result.onLeft { fail("Can not rename directory to empty directory: $it") }
            assertThat(Path(dstDirectory, "testfile.txt")).isRegularFile()
            assertThat(srcDirectory).isNotExists()
        }
    }

    @Test
    public fun rename_directory_to_nonempty_directory_should_fail() {
        val srcDirectory = tempFolder.createTestDirectory("testdirectory")
        val dstDirectory = tempFolder.createTestDirectory("dstDirectory")
        tempFolder.createTestFile("dstDirectory/testfile.txt")

        val errno = createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcDirectory.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstDirectory.name.toVirtualPath(),
                ),
            )
        }.fold(ifLeft = { it.errno }, ifRight = { FileSystemErrno.SUCCESS })

        assertThat(errno).isEqualTo(FileSystemErrno.NOTEMPTY)
    }

    @Test
    public fun rename_directory_to_file_should_fail() {
        val srcDirectory = tempFolder.createTestDirectory("testdirectory")
        val dstFile = tempFolder.createTestFile("dstFile.txt")

        val errno = createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcDirectory.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstFile.name.toVirtualPath(),
                ),
            )
        }.fold(ifLeft = { it.errno }, ifRight = { FileSystemErrno.SUCCESS })

        assertThat(errno).isEqualTo(FileSystemErrno.NOTDIR)
    }

    @Test
    public fun opened_renamed_directory_should_be_readable_after_renaming() {
        val srcDirectory = tempFolder.createTestDirectory("srcDirectory")
        val dstDirectory = tempFolder.path("dstDirectory")
        tempFolder.createTestFile("srcDirectory/testfile.txt")

        createTestFileSystem().use { fileSystem ->
            val openedSrcDirectoryFd = fileSystem.execute(
                Open,
                Open(srcDirectory.name.toVirtualPath(), tempFolderDirectoryFd, OpenFileFlag.O_DIRECTORY, 0),
            ).getOrElse { fail("Can not open source directory") }

            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcDirectory.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstDirectory.name.toVirtualPath(),
                ),
            ).getOrElse { fail("Can not rename source directory") }

            val testFilestat: StructStat = fileSystem.execute(
                Stat,
                Stat("testfile.txt".toVirtualPath(), DirectoryFd(openedSrcDirectoryFd)),
            ).getOrElse { fail("Can not get attributes of test file in source directory") }

            assertThat(testFilestat.size).isEqualTo(TEST_CONTENT.encodeToByteArray().size.toLong())
        }
    }

    @Test
    public fun rename_symlink_success_case() {
        val targetFile = tempFolder.createTestFile("target.txt")
        val srcSymlink = tempFolder.createTestSymlink(targetFile.name, "testlink")
        val dstSymlink = tempFolder.path("dstLink")

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcSymlink.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstSymlink.name.toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename directory: $it") }
        }

        assertThat(targetFile).isExists()
        val fileContent = tempFolder.readFileContentToString(targetFile.name)

        assertThat(fileContent).isEqualTo(TEST_CONTENT)
        assertThat(srcSymlink).isNotExists()
        assertThat(dstSymlink).isExists() // XXX should be symlink
    }
}
