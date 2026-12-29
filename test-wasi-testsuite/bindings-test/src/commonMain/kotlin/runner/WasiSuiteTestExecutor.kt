/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.bindings.test.runner

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.common.api.Logger
import at.released.weh.filesystem.test.fixtures.stdio.TestSinkProvider
import at.released.weh.filesystem.test.fixtures.stdio.TestSourceProvider
import at.released.weh.host.CommandArgsProvider
import at.released.weh.host.EmbedderHost
import at.released.weh.host.SystemEnvProvider
import at.released.weh.test.logger.TestLogger
import at.released.weh.wasi.bindings.test.ext.copyTestFixtures
import co.touchlab.kermit.Severity.Verbose
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.readString
import kotlinx.serialization.json.Json

/**
 * WASI Test suite test executor.
 *
 * See [WASI Test Suite](https://github.com/WebAssembly/wasi-testsuite/blob/main/doc/specification.md)
 */
public class WasiSuiteTestExecutor(
    private val testsRoot: Path,
    private val testName: String,
    private val wasmTestRuntime: WasmTestRuntime,
    private val tempRoot: Path,
    private val fileSystem: FileSystem = SystemFileSystem,
    private val logger: Logger = TestLogger(minSeverity = Verbose),
) {
    private val argumentsFilePath: Path get() = Path(testsRoot, "$testName.json")
    private val wasmFilePath: Path get() = Path(testsRoot, "$testName.wasm")
    private val testStdout = TestSinkProvider()
    private val testStderr = TestSinkProvider()

    public fun runTest() {
        val wasmBytes = readWasm()
        val arguments = readArguments().withPlatformDefaults()

        // Each test gets a writable copy of its fixtures, mounted at the guest's root.
        arguments.root?.let {
            fileSystem.copyTestFixtures(Path(testsRoot, it), tempRoot)
        }
        val exitCode: Int = setupHost(arguments).use { host: EmbedderHost ->
            wasmTestRuntime.runTest(
                wasmFile = wasmBytes,
                host = host,
                arguments = arguments,
                rootDir = tempRoot,
            )
        }

        val stdout = testStdout.readContent()
        val stderr = testStderr.readContent()

        if (!wasmTestRuntime.hasOwnStdioTests) {
            logger.i { "stdout: $stdout" }
            logger.i { "stderr: $stderr" }
        }

        assertThat(exitCode).isEqualTo(arguments.exitCode)

        if (!wasmTestRuntime.hasOwnStdioTests) {
            arguments.stdout?.let { assertThat(stdout).isEqualTo(it) }
            arguments.stderr?.let { assertThat(stderr).isEqualTo(it) }
        }
    }

    private fun readArguments(): WasiTestsuiteArguments {
        if (!fileSystem.exists(argumentsFilePath)) {
            return WasiTestsuiteArguments()
        }

        return Json.decodeFromString(
            fileSystem.source(argumentsFilePath).buffered().use { it.readString() },
        )
    }

    private fun readWasm(): ByteArray = fileSystem.source(wasmFilePath).buffered().use { it.readByteArray() }

    private fun setupHost(
        arguments: WasiTestsuiteArguments,
    ): EmbedderHost = EmbedderHost {
        logger = this@WasiSuiteTestExecutor.logger
        commandArgs = CommandArgsProvider { listOf("testproc") + arguments.args }
        systemEnv = SystemEnvProvider(arguments::env)
        // Give each guest its own stdin so closing one host cannot close System.in for later JVM tests.
        stdin = TestSourceProvider()
        stdout = testStdout
        stderr = testStderr
        fileSystem {
            unrestricted = false
            if (arguments.root != null) {
                addPreopenedDirectory(
                    realPath = tempRoot.toString(),
                    virtualPath = "/",
                )
            }
        }
    }
}
