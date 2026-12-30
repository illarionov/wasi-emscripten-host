/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.filesystem.dsl.FileSystemCommonConfig
import at.released.weh.filesystem.posix.stdio.PosixStandardInputOutput
import at.released.weh.filesystem.stdio.StandardInputOutput
import at.released.weh.filesystem.stdio.StdioSink
import at.released.weh.filesystem.stdio.StdioSource
import at.released.weh.filesystem.windows.WindowsFileSystemImpl
import at.released.weh.host.clock.Clock
import at.released.weh.host.clock.MonotonicClock
import at.released.weh.host.windows.clock.WindowsClock
import at.released.weh.host.windows.clock.WindowsMonotonicClock

public object WindowsFileSystem : FileSystemEngine<Nothing> {
    @InternalWasiEmscriptenHostApi
    override fun create(
        commonConfig: FileSystemCommonConfig,
        engineConfig: Nothing.() -> Unit,
    ): FileSystem = createWithClocks(commonConfig, WindowsClock, WindowsMonotonicClock)

    internal fun withClocks(
        realtimeClock: Clock,
        monotonicClock: MonotonicClock,
    ): FileSystemEngine<Nothing> = object : FileSystemEngine<Nothing> {
        @InternalWasiEmscriptenHostApi
        override fun create(
            commonConfig: FileSystemCommonConfig,
            engineConfig: Nothing.() -> Unit,
        ): FileSystem = createWithClocks(commonConfig, realtimeClock, monotonicClock)
    }

    private fun createWithClocks(
        commonConfig: FileSystemCommonConfig,
        realtimeClock: Clock,
        monotonicClock: MonotonicClock,
    ): FileSystem {
        val stdioConfig = commonConfig.stdioConfig
        val stdio = object : StandardInputOutput {
            override val stdinProvider: StdioSource.Provider =
                stdioConfig.stdinProvider ?: PosixStandardInputOutput.stdinProvider
            override val stdoutProvider: StdioSink.Provider =
                stdioConfig.stdoutProvider ?: PosixStandardInputOutput.stdoutProvider
            override val stderrProvider: StdioSink.Provider =
                stdioConfig.stderrProvider ?: PosixStandardInputOutput.stderrProvider
        }

        return WindowsFileSystemImpl(
            interceptors = commonConfig.interceptors,
            logger = commonConfig.logger,
            stdio = stdio,
            isRootAccessAllowed = commonConfig.unrestricted,
            currentWorkingDirectory = commonConfig.currentWorkingDirectory,
            preopenedDirectories = commonConfig.preopenedDirectories,
            realtimeClock = realtimeClock,
            monotonicClock = monotonicClock,
        )
    }
}
