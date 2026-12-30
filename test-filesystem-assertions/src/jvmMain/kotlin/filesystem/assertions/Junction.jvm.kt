/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions

import kotlinx.io.files.Path

public actual fun createJunction(target: Path, junction: Path): AutoCloseable {
    runCommand("mklink", "/J", junction.toString(), target.toString())
    return AutoCloseable { runCommand("rmdir", junction.toString()) }
}

private fun runCommand(vararg args: String) {
    val process = ProcessBuilder(listOf("cmd.exe", "/d", "/c") + args)
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    check(process.waitFor() == 0) { "Failed to run ${args.first()}: $output" }
}
