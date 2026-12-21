/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.emcripten.runtime.function

import assertk.assertThat
import assertk.assertions.endsWith
import assertk.assertions.isBetween
import at.released.tempfolder.sync.createTempDirectory
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.test.fixtures.TestMemory
import kotlinx.io.files.Path
import kotlin.test.Test

class SyscallGetcwdFunctionHandleTest {
    @Test
    fun getcwd_writes_the_configured_working_directory() =
        createTempDirectory { prefix = "weh-getcwd-" }.use { directory ->
            val workingDirectory = directory.absolutePath().asString()
            val directoryName = Path(workingDirectory).name
            val bufferAddress = 64
            val bufferSize = 4096
            val memory = TestMemory()

            val bytesWritten = EmbedderHost {
                fileSystem {
                    unrestricted = true
                    currentWorkingDirectory = workingDirectory
                }
            }.use { host ->
                SyscallGetcwdFunctionHandle(host).execute(memory, bufferAddress, bufferSize)
            }

            assertThat(bytesWritten).isBetween(1, bufferSize)
            val guestPath = memory.bytes.decodeToString(bufferAddress, bufferAddress + bytesWritten)
            // Parent directories may be resolved differently on each platform.
            assertThat(guestPath).endsWith("/$directoryName\u0000")
        }
}
