/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.bindings.test.ext

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.io.files.Path
import java.io.File
import java.util.zip.ZipInputStream

internal actual val wasiTestsuiteRoot: Path by lazy {
    val context = InstrumentationRegistry.getInstrumentation().context
    val root = File(context.cacheDir, "wasi-testsuite")
    // Re-extract the bundled revision so removed fixtures cannot survive an APK update.
    check(root.deleteRecursively()) { "Cannot clear the WASI Testsuite cache" }
    ZipInputStream(context.assets.open("wasi-testsuite.zip")).use { archive ->
        while (true) {
            val entry = archive.nextEntry ?: break
            val file = File(root, entry.name)
            if (entry.isDirectory) {
                file.mkdirs()
            } else {
                file.parentFile?.mkdirs()
                file.outputStream().use { archive.copyTo(it) }
            }
        }
    }
    Path(root.absolutePath)
}
