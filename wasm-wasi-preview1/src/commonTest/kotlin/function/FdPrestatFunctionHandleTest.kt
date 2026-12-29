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
import at.released.weh.wasi.preview1.type.Errno.SUCCESS
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlin.test.Test

class FdPrestatFunctionHandleTest {
    @Test
    fun preopens_should_report_the_guest_name_and_its_utf8_length() {
        createTempDirectory { prefix = "weh-prestat-" }.use { directory ->
            val root = directory.absolutePath().asString()
            listOf(".", "/data").forEach { alias ->
                EmbedderHost {
                    fileSystem { addPreopenedDirectory(root, alias) }
                }.use { host ->
                    assertPreopenName(host, alias)
                }
            }
        }
    }

    @Test
    fun the_working_directory_should_be_exposed_as_dot() {
        createTempDirectory { prefix = "weh-cwd-" }.use { directory ->
            EmbedderHost {
                fileSystem { currentWorkingDirectory = directory.absolutePath().asString() }
            }.use { host ->
                assertPreopenName(host, ".")
            }
        }
    }

    private fun assertPreopenName(host: EmbedderHost, name: String) {
        val memory = TestMemory()
        val fd = 3
        val prestatAddr = 64
        val nameAddr = 128
        val expected = name.encodeToByteArray()

        // fd_prestat_get reports the byte length the guest needs to allocate.
        assertThat(FdPrestatGetFunctionHandle(host).execute(memory, fd, prestatAddr)).isEqualTo(SUCCESS)
        val length = memory.readI32(prestatAddr + 4)
        assertThat(length).isEqualTo(expected.size)

        // An exactly sized buffer must receive the original guest name.
        assertThat(FdPrestatDirNameFunctionHandle(host).execute(memory, fd, nameAddr, length)).isEqualTo(SUCCESS)
        assertThat(memory.bytes.copyOfRange(nameAddr, nameAddr + length)).isEqualTo(expected)
    }
}
