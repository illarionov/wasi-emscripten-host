/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.stat

import kotlinx.io.files.Path
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes

internal actual fun Path.hasStableFileId(): Boolean {
    val path = Paths.get(toString())
    return "unix" in path.fileSystem.supportedFileAttributeViews() ||
            Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey() != null
}

internal actual fun Path.reportsLinkCount(): Boolean =
    "unix" in Paths.get(toString()).fileSystem.supportedFileAttributeViews()
