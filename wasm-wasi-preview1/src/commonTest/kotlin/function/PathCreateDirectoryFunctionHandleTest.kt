/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.function

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.tempfolder.sync.createTempDirectory
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.preview1.ext.toVirtualPath
import at.released.weh.wasi.preview1.ext.writeFilesystemPath
import at.released.weh.wasi.preview1.type.Errno.EXIST
import at.released.weh.wasi.preview1.type.Errno.SUCCESS
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.test.Test

class PathCreateDirectoryFunctionHandleTest {
    @Test
    fun path_create_directory_reports_existing_names() =
        createTempDirectory { prefix = "weh-mkdir-" }.use { directory ->
            val root = directory.absolutePath().asString()
            val existingFile = Path(root, "existing-file")
            val content = "Existing file content"
            SystemFileSystem.sink(existingFile).buffered().use { it.writeString(content) }

            // Independent hosts share the directory and only the first creation succeeds.
            val memory = TestMemory()
            listOf(
                "job" to SUCCESS,
                "job" to EXIST,
                existingFile.name to EXIST,
            ).forEach { (name, expectedErrno) ->
                val pathSize = memory.writeFilesystemPath(0, name.toVirtualPath())
                val errno = EmbedderHost {
                    fileSystem { addPreopenedDirectory(root, "/") }
                }.use { host ->
                    PathCreateDirectoryFunctionHandle(host)
                        .execute(
                            memory = memory,
                            fd = 3,
                            path = 0,
                            pathSize = pathSize,
                        )
                }
                assertThat(errno, name = "mkdir $name").isEqualTo(expectedErrno)
            }

            // A collision leaves the existing directory and file in place.
            assertThat(SystemFileSystem.metadataOrNull(Path(root, "job"))?.isDirectory).isEqualTo(true)
            assertThat(SystemFileSystem.source(existingFile).buffered().use { it.readString() }).isEqualTo(content)
        }
}
