/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.bindings.test.ext

import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path

internal fun FileSystem.copyTestFixtures(
    srcDir: Path,
    dstDir: Path,
) {
    for (entry in list(srcDir)) {
        // The upstream runner deletes these artifacts before each run. Leave the checkout untouched.
        if (entry.name.endsWith(".cleanup")) {
            continue
        }

        val destination = Path(dstDir, entry.name)
        val metadata = checkNotNull(metadataOrNull(entry)) { "Missing fixture: $entry" }
        when {
            metadata.isDirectory -> {
                createDirectories(destination, mustCreate = true)
                copyTestFixtures(entry, destination)
            }

            metadata.isRegularFile -> source(entry).buffered().use { source ->
                sink(destination).use { sink -> source.transferTo(sink) }
            }

            else -> error("Unsupported fixture: $entry")
        }
    }
}
