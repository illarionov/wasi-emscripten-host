/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.rename

import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.FileSystemErrno
import at.released.weh.filesystem.model.FileSystemErrno.ISDIR
import at.released.weh.filesystem.op.fdattributes.FdAttributes
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag
import at.released.weh.filesystem.op.readwrite.FileSystemByteBuffer
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.ReadWriteStrategy
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.stat.StructStat
import at.released.weh.filesystem.test.fixtures.toVirtualPath
import at.released.weh.filesystem.testutil.BaseFileSystemIntegrationTest
import at.released.weh.filesystem.testutil.TEST_CONTENT
import at.released.weh.filesystem.testutil.TEST_FILE_NAME
import at.released.weh.filesystem.testutil.createTestDirectory
import at.released.weh.filesystem.testutil.createTestFile
import at.released.weh.filesystem.testutil.createTestSymlink
import at.released.weh.filesystem.testutil.path
import at.released.weh.filesystem.testutil.readFileContentToString
import at.released.weh.filesystem.testutil.tempFolderDirectoryFd
import at.released.weh.test.filesystem.assertions.isDirectory
import at.released.weh.test.filesystem.assertions.isExists
import at.released.weh.test.filesystem.assertions.isNotExists
import at.released.weh.test.filesystem.assertions.isRegularFile
import at.released.weh.test.ignore.annotations.IgnoreJvm
import at.released.weh.test.ignore.annotations.IgnoreMingw
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.fail

class RenameTest : BaseFileSystemIntegrationTest() {
    @Test
    public fun rename_file_success_case() {
        val testFilePath = tempFolder.createTestFile(TEST_FILE_NAME, TEST_CONTENT)

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    TEST_FILE_NAME.toVirtualPath(),
                    tempFolderDirectoryFd,
                    "newfile.txt".toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename file: $it") }
        }
        val newFileContent = tempFolder.readFileContentToString("newfile.txt")

        assertThat(newFileContent).isEqualTo(TEST_CONTENT)
        assertThat(testFilePath).isNotExists()
    }

    @Test
    public fun rename_file_to_itself_should_do_nothing() {
        val testFilePath = tempFolder.createTestFile(TEST_FILE_NAME, TEST_CONTENT)

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    testFilePath.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    testFilePath.name.toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename file: $it") }
        }

        // XXX: need check that last modified is not changing
        assertThat(testFilePath).isExists()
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
    @IgnoreJvm
    @IgnoreMingw
    public fun overwritten_opened_file_should_be_readable() {
        val srcFile = tempFolder.createTestFile()
        val dstFile = tempFolder.createTestFile("dstfile.txt", "dstContent")

        createTestFileSystem().use { fileSystem ->
            fileSystem.execute(
                Open,
                Open(srcFile.name.toVirtualPath(), tempFolderDirectoryFd, OpenFileFlag.O_RDONLY, 0),
            ).getOrElse { fail("Can not open source file") }
            val openedDstFile = fileSystem.execute(
                Open,
                Open(dstFile.name.toVirtualPath(), tempFolderDirectoryFd, OpenFileFlag.O_RDONLY, FD_APPEND),
            ).getOrElse { fail("Can not open destination file") }

            fileSystem.execute(
                Rename,
                Rename(
                    tempFolderDirectoryFd,
                    srcFile.name.toVirtualPath(),
                    tempFolderDirectoryFd,
                    dstFile.name.toVirtualPath(),
                ),
            ).onLeft { fail("Can not rename file: $it") }

            @Suppress("MagicNumber")
            val bbuf = FileSystemByteBuffer(ByteArray(100))

            val readBytes: ULong = fileSystem.execute(
                ReadFd,
                ReadFd(openedDstFile, listOf(bbuf), ReadWriteStrategy.CurrentPosition),
            ).getOrElse { fail("Can not read renamed file: $it") }

            assertThat(srcFile).isNotExists()
            assertThat(readBytes.toInt()).isEqualTo("dstContent".encodeToByteArray().size)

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
